# ruff: noqa: T201
"""Minimal MCP client for exercising Mealie's OAuth flow end to end.

Usage:
    uv run python dev/scripts/mcp_auth_client.py https://mealie.example.com/mcp
    uv run python dev/scripts/mcp_auth_client.py https://mealie.example.com/mcp --probe

--probe registers a client and requests authorization without a browser, then
reports where Mealie sends the request: the consent page (healthy) or straight
back to the callback with an OAuth error.
"""

import argparse
import asyncio
import logging
import threading
import webbrowser
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import parse_qs, urlsplit

import httpx2
from mcp.client.auth import AuthorizationCodeResult, OAuthClientProvider, OAuthFlowError, TokenStorage
from mcp.client.session import ClientSession
from mcp.client.streamable_http import streamable_http_client
from mcp.shared.auth import OAuthClientInformationFull, OAuthClientMetadata, OAuthToken


class ProbeDone(Exception):
    pass


class MemoryStorage(TokenStorage):
    def __init__(self) -> None:
        self.tokens: OAuthToken | None = None
        self.client_info: OAuthClientInformationFull | None = None

    async def get_tokens(self) -> OAuthToken | None:
        return self.tokens

    async def set_tokens(self, tokens: OAuthToken) -> None:
        self.tokens = tokens

    async def get_client_info(self) -> OAuthClientInformationFull | None:
        return self.client_info

    async def set_client_info(self, client_info: OAuthClientInformationFull) -> None:
        self.client_info = client_info
        print(f"[register] client_id={client_info.client_id}")


class CallbackServer:
    """Loopback HTTP server that captures the authorization redirect."""

    def __init__(self, port: int) -> None:
        self.params: dict[str, str] = {}
        self.done = threading.Event()
        outer = self

        class Handler(BaseHTTPRequestHandler):
            def do_GET(self) -> None:
                query = parse_qs(urlsplit(self.path).query)
                outer.params = {k: v[0] for k, v in query.items()}
                self.send_response(200)
                self.send_header("Content-Type", "text/plain")
                self.end_headers()
                self.wfile.write(b"Authorization received. You can close this tab.")
                outer.done.set()

            def log_message(self, *_: object) -> None:
                pass

        self.server = HTTPServer(("127.0.0.1", port), Handler)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()

    async def wait(self) -> dict[str, str]:
        await asyncio.to_thread(self.done.wait, 300)
        self.server.shutdown()
        return self.params


def describe(location: str, callback: str) -> str:
    parts = urlsplit(location)
    query = {k: v[0] for k, v in parse_qs(parts.query).items()}
    if location.startswith(callback):
        if "error" in query:
            return f"REJECTED -> callback with error={query['error']!r} description={query.get('error_description')!r}"
        return "UNEXPECTED -> callback without consent (code issued)"
    if parts.path.endswith("/oauth/consent"):
        return "OK -> Mealie consent page (you'd sign in and approve here)"
    return f"OTHER -> {location}"


async def run(server_url: str, port: int, scope: str | None, probe: bool) -> None:
    callback = f"http://127.0.0.1:{port}/callback"
    receiver = None if probe else CallbackServer(port)

    async def redirect_handler(url: str) -> None:
        print(f"[authorize] {url}")
        async with httpx2.AsyncClient(follow_redirects=False, timeout=15) as client:
            response = await client.get(url)
        location = response.headers.get("location", "")
        if response.status_code not in (301, 302, 303, 307, 308):
            print(f"[authorize] HTTP {response.status_code}: {response.text[:500]}")
        else:
            print(f"[authorize] HTTP {response.status_code} {describe(location, callback)}")
        if probe:
            raise ProbeDone
        print("[browser] opening authorization page; sign in and approve")
        webbrowser.open(url)

    async def callback_handler() -> AuthorizationCodeResult:
        assert receiver is not None
        params = await receiver.wait()
        if "error" in params:
            raise OAuthFlowError(f"Authorization failed: {params['error']} {params.get('error_description', '')}")
        print("[callback] authorization code received")
        return AuthorizationCodeResult(code=params["code"], state=params.get("state"), iss=params.get("iss"))

    auth = OAuthClientProvider(
        server_url=server_url,
        client_metadata=OAuthClientMetadata(
            client_name="Mealie MCP test client",
            redirect_uris=[callback],
            grant_types=["authorization_code", "refresh_token"],
            response_types=["code"],
            token_endpoint_auth_method="none",
            scope=scope,
        ),
        storage=MemoryStorage(),
        redirect_handler=redirect_handler,
        callback_handler=callback_handler,
    )

    async with httpx2.AsyncClient(auth=auth, timeout=30) as http_client:
        async with streamable_http_client(server_url, http_client=http_client) as (read, write):
            async with ClientSession(read, write) as session:
                info = await session.initialize()
                print(f"[mcp] connected to {info.server_info.name} {info.server_info.version}")
                tools = await session.list_tools()
                for tool in tools.tools:
                    print(f"[mcp] tool: {tool.name}")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("server_url", help="MCP endpoint, e.g. https://mealie.example.com/mcp")
    parser.add_argument("--port", type=int, default=33418, help="loopback callback port")
    parser.add_argument("--scope", help="space-separated scopes to request (default: server's advertised scope)")
    parser.add_argument("--probe", action="store_true", help="check where authorization lands without a browser")
    args = parser.parse_args()
    if args.probe:
        # The SDK logs the deliberate probe stop as an OAuth flow error
        logging.getLogger("mcp.client.auth").setLevel(logging.CRITICAL)
    try:
        asyncio.run(run(args.server_url, args.port, args.scope, args.probe))
    except* ProbeDone:
        pass


if __name__ == "__main__":
    main()
