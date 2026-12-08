"""Launch provider-owned ACP agents with a private home and a minimal environment."""

import asyncio
import contextlib
import json
import os
import signal
import sys
from pathlib import Path

SOCKET_DIR = Path("/run/mealie-acp")
AGY_SETTINGS = {
    "agentMode": "",
    "toolPermission": "strict",
    "allowNonWorkspaceAccess": False,
    "permissions": {"deny": ["command(*)", "read_file(*)", "write_file(*)", "read_url(*)"]},
}
COMMANDS = {
    "claude": ("claude-agent-acp", "--hide-claude-auth"),
    "codex": ("codex-acp",),
    "agy": (
        "agy",
        "--settings",
        json.dumps(AGY_SETTINGS),
        "acp",
        "--disable-telemetry",
        "--include-default-customizations=false",
    ),
}
LOGIN_COMMANDS = {
    "claude": ("claude-agent-acp", "--cli", "auth", "login", "--console"),
    "codex": ("codex-acp", "cli", "login", "--device-auth"),
    "agy": ("agy", "acp", "--login"),
}


def agent_environment(home: Path, provider: str) -> tuple[Path, dict[str, str]]:
    cwd, tmp = home / "workspace", home / "tmp"
    for path in (home, cwd, tmp):
        path.mkdir(mode=0o700, parents=True, exist_ok=True)
    env = {key: os.environ[key] for key in ("PATH", "LANG", "LC_ALL", "TERM") if key in os.environ}
    env.update(HOME=str(home), TMPDIR=str(tmp), AGY_CLI_DISABLE_AUTO_UPDATE="true", DISABLE_AUTOUPDATER="1")
    if provider == "codex":
        codex_home = home / ".codex"
        codex_home.mkdir(mode=0o700, exist_ok=True)
        env.update(
            NO_BROWSER="1",
            CODEX_HOME=str(codex_home),
            SHELL="/bin/sh",
            INITIAL_AGENT_MODE="read-only",
            CODEX_CONFIG=json.dumps(
                {
                    "approval_policy": "on-request",
                    "web_search": "live",
                    "features": {"shell_tool": False, "view_image": False, "multi_agent": False, "hooks": False},
                }
            ),
        )
    return cwd, env


async def stop_agent(child: asyncio.subprocess.Process) -> None:
    with contextlib.suppress(ProcessLookupError):
        os.killpg(child.pid, signal.SIGTERM)
    try:
        await asyncio.wait_for(child.wait(), timeout=3)
    except TimeoutError:
        with contextlib.suppress(ProcessLookupError):
            os.killpg(child.pid, signal.SIGKILL)
        await child.wait()


async def _relay(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
    while data := await reader.read(65536):
        writer.write(data)
        await writer.drain()


async def _serve_agent(provider: str, root: Path, reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
    try:
        cwd, env = agent_environment(root / provider, provider)
        child = await asyncio.create_subprocess_exec(
            *COMMANDS[provider],
            cwd=cwd,
            env=env,
            stdin=asyncio.subprocess.PIPE,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.DEVNULL,
            start_new_session=True,
        )
        assert child.stdin and child.stdout
        with contextlib.suppress(OSError):
            to_agent = asyncio.create_task(_relay(reader, child.stdin))
            from_agent = asyncio.create_task(_relay(child.stdout, writer))
            relays = (to_agent, from_agent)
            try:
                await asyncio.wait(relays, return_when=asyncio.FIRST_COMPLETED)
            finally:
                for relay in relays:
                    relay.cancel()
                await asyncio.gather(*relays, return_exceptions=True)
                await stop_agent(child)
    finally:
        writer.close()
        with contextlib.suppress(OSError):
            await writer.wait_closed()


async def _listen(provider: str, root: Path) -> None:
    async def connect(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        await _serve_agent(provider, root, reader, writer)

    address = SOCKET_DIR / f"{provider}.sock"
    address.unlink(missing_ok=True)
    async with await asyncio.start_unix_server(connect, path=address) as server:
        address.chmod(0o660)
        await server.serve_forever()


async def _run(root: Path) -> None:
    async with asyncio.TaskGroup() as listeners:
        for provider in COMMANDS:
            listeners.create_task(_listen(provider, root))


def main() -> None:
    if os.geteuid() == 0:
        raise SystemExit("Run the ACP broker and provider login as the Mealie ACP user.")
    os.umask(0o077)
    root = Path(os.environ.get("ACP_HOME") or "/var/lib/mealie-acp")
    if sys.argv[1:] == ["serve"]:
        asyncio.run(_run(root))
        return
    if len(sys.argv) == 3 and sys.argv[1] == "login" and (provider := sys.argv[2]) in LOGIN_COMMANDS:
        cwd, env = agent_environment(root / provider, provider)
        os.chdir(cwd)
        argv = LOGIN_COMMANDS[provider]
        os.execvpe(argv[0], argv, env)
    raise SystemExit("Usage: mealie-acp-login claude|codex|agy")


if __name__ == "__main__":
    main()
