import socket
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

import uvicorn
from mcp.server.auth.middleware.auth_context import AuthContextMiddleware
from mcp.server.auth.middleware.bearer_auth import AuthenticatedUser
from starlette.responses import Response
from starlette.types import Receive, Scope, Send

from mealie.mcp.open_food_facts import FOOD_MCP_PATH, food_mcp
from mealie.mcp.server import mcp
from mealie.services.ai.ask_ai_acp import ask_ai_acp


async def _handle_mcp(scope: Scope, receive: Receive, send: Send) -> None:
    server = food_mcp if scope["path"] == FOOD_MCP_PATH else mcp
    await server.session_manager.handle_request(scope, receive, send)


authenticated_mcp = AuthContextMiddleware(_handle_mcp)


async def _private_mcp(scope: Scope, receive: Receive, send: Send) -> None:
    if scope["type"] != "http" or scope.get("path") not in {"/mcp", FOOD_MCP_PATH}:
        await Response(status_code=404)(scope, receive, send)
        return

    authorization = dict(scope.get("headers", [])).get(b"authorization", b"").decode("latin-1")
    scheme, _, credential = authorization.partition(" ")
    token = ask_ai_acp.mcp_access_token(credential) if scheme.lower() == "bearer" else None
    if token is None:
        await Response(status_code=401)(scope, receive, send)
        return

    await authenticated_mcp({**scope, "user": AuthenticatedUser(token)}, receive, send)


@asynccontextmanager
async def private_mcp() -> AsyncIterator[str]:
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        listener.listen()
        port = listener.getsockname()[1]
        config = uvicorn.Config(
            _private_mcp, lifespan="off", log_config=None, access_log=False, proxy_headers=False, ws="none"
        )
        server = uvicorn.Server(config)
        config.load()
        server.lifespan = config.lifespan_class(config)
        await server.startup(sockets=[listener])
        try:
            yield f"http://127.0.0.1:{port}/mcp"
        finally:
            await server.shutdown(sockets=[listener])
