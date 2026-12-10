"""Interactive in-site PTY login manager for ACP providers (Claude, Codex, Antigravity).

Supports both local development (direct PTY) and Docker production (via /run/mealie-acp/login.sock).
"""

from __future__ import annotations

import asyncio
import contextlib
import errno
import json
import logging
import os
import pty
import re
import shutil
import signal
import time
from dataclasses import dataclass, field
from typing import Literal

from mealie.core.config import PRODUCTION
from mealie.schema.ai.mise_ai import AskAiProvider
from mealie.services.ai.acp_agent import LOGIN_COMMANDS, SOCKET_DIR, agent_environment
from mealie.services.ai.ask_ai_acp import agent_home, ask_ai_acp

logger = logging.getLogger(__name__)

LoginState = Literal["idle", "running", "succeeded", "failed"]

ANSI_ESCAPE_RE = re.compile(r"\x1b(?:[@-Z\\-_]|\[[0-?]*[ -/]*[@-~]|\][^\x07\x1b]*(?:\x07|\x1b\\))")
URL_RE = re.compile(r"https://[^\s\"'<>)\]]+")
DEVICE_CODE_RE = re.compile(r"\b([A-Z0-9]{4,5}-[A-Z0-9]{4,5})\b")
LOGIN_TIMEOUT_SECONDS = 900.0  # 15 minutes


def _strip_ansi(text: str) -> str:
    cleaned = ANSI_ESCAPE_RE.sub("", text)
    return cleaned.replace("\r\n", "\n").replace("\r", "\n")


@dataclass
class AcpLoginSession:
    provider: AskAiProvider
    master_fd: int | None = None
    process: asyncio.subprocess.Process | None = None
    sock_reader: asyncio.StreamReader | None = None
    sock_writer: asyncio.StreamWriter | None = None
    status: LoginState = "running"
    url: str | None = None
    device_code: str | None = None
    needs_code: bool = False
    output: str = ""
    error: str | None = None
    started_at: float = field(default_factory=time.monotonic)
    reader_task: asyncio.Task[None] | None = None

    def to_dict(self) -> dict[str, object]:
        return {
            "provider": self.provider.value,
            "status": self.status,
            "url": self.url,
            "device_code": self.device_code,
            "needs_code": self.needs_code,
            "output": self.output[-2000:],
            "error": self.error,
        }


class AcpLoginManager:
    """Supervises one interactive ACP provider login session at a time."""

    def __init__(self) -> None:
        self._session: AcpLoginSession | None = None
        self._lock = asyncio.Lock()

    def status_dict(self) -> dict[str, object]:
        if self._session is None:
            return {
                "provider": None,
                "status": "idle",
                "url": None,
                "device_code": None,
                "needs_code": False,
                "output": "",
                "error": None,
            }
        return self._session.to_dict()

    async def start(self, provider: AskAiProvider) -> dict[str, object]:
        if provider == AskAiProvider.api or provider.value not in LOGIN_COMMANDS:
            raise ValueError(f"Provider {provider.value!r} does not support ACP sign-in.")

        login_sock = SOCKET_DIR / "login.sock"
        use_broker = PRODUCTION or login_sock.is_socket()

        if use_broker:
            if not login_sock.is_socket():
                raise FileNotFoundError("ACP broker login socket is unavailable.")
            async with self._lock:
                await self._stop_locked()
                reader, writer = await asyncio.open_unix_connection(login_sock)
                writer.write((json.dumps({"provider": provider.value}) + "\n").encode("utf-8"))
                await writer.drain()
                session = AcpLoginSession(
                    provider=provider,
                    sock_reader=reader,
                    sock_writer=writer,
                    needs_code=provider in (AskAiProvider.claude, AskAiProvider.agy),
                )
                session.reader_task = asyncio.create_task(self._watch_broker(session))
                self._session = session
        else:
            cmd = LOGIN_COMMANDS[provider.value]
            if shutil.which(cmd[0]) is None:
                raise FileNotFoundError(f"ACP binary {cmd[0]!r} was not found on PATH.")
            async with self._lock:
                await self._stop_locked()
                cwd, env = agent_environment(agent_home(provider), provider.value)
                env.update(NO_BROWSER="1", BROWSER="true", TERM="xterm-256color")

                master_fd, slave_fd = pty.openpty()
                try:
                    proc = await asyncio.create_subprocess_exec(
                        *cmd,
                        cwd=cwd,
                        env=env,
                        stdin=slave_fd,
                        stdout=slave_fd,
                        stderr=slave_fd,
                        start_new_session=True,
                    )
                except BaseException:
                    os.close(master_fd)
                    os.close(slave_fd)
                    raise
                finally:
                    with contextlib.suppress(OSError):
                        os.close(slave_fd)

                os.set_blocking(master_fd, False)
                session = AcpLoginSession(
                    provider=provider,
                    master_fd=master_fd,
                    process=proc,
                    needs_code=provider in (AskAiProvider.claude, AskAiProvider.agy),
                )
                session.reader_task = asyncio.create_task(self._watch_local(session))
                self._session = session

        # Wait briefly so the initial OAuth URL / device code is already parsed on return
        deadline = time.monotonic() + 3.0
        while time.monotonic() < deadline:
            if session.status != "running":
                break
            if session.url and (provider != AskAiProvider.codex or session.device_code):
                break
            await asyncio.sleep(0.1)

        return session.to_dict()

    async def submit_code(self, code: str) -> dict[str, object]:
        cleaned = code.strip()
        if not cleaned:
            raise ValueError("Enter the authorization code or callback URL.")

        async with self._lock:
            session = self._session
            if session is None or session.status != "running":
                raise RuntimeError("No active ACP sign-in session.")
            try:
                if session.sock_writer is not None:
                    payload = json.dumps({"action": "input", "data": cleaned + "\n"}) + "\n"
                    session.sock_writer.write(payload.encode("utf-8"))
                    await session.sock_writer.drain()
                elif session.master_fd is not None:
                    os.write(session.master_fd, (cleaned + "\n").encode("utf-8"))
                else:
                    raise RuntimeError("Sign-in channel is closed.")
            except OSError as exc:
                raise RuntimeError("Could not send code to the sign-in process.") from exc

        deadline = time.monotonic() + 2.0
        while time.monotonic() < deadline and session.status == "running":
            await asyncio.sleep(0.1)

        return session.to_dict()

    async def cancel(self) -> dict[str, object]:
        async with self._lock:
            await self._stop_locked()
        return self.status_dict()

    async def _stop_locked(self) -> None:
        session = self._session
        self._session = None
        if session is None:
            return
        if session.reader_task and not session.reader_task.done():
            session.reader_task.cancel()
            with contextlib.suppress(asyncio.CancelledError):
                await session.reader_task
        await self._cleanup_session(session)

    async def _cleanup_session(self, session: AcpLoginSession) -> None:
        if session.sock_writer is not None:
            session.sock_writer.close()
            with contextlib.suppress(OSError):
                await session.sock_writer.wait_closed()
            session.sock_writer = None
        if session.process is not None and session.process.returncode is None:
            with contextlib.suppress(ProcessLookupError):
                os.killpg(session.process.pid, signal.SIGTERM)
            try:
                await asyncio.wait_for(session.process.wait(), timeout=2.0)
            except TimeoutError:
                with contextlib.suppress(ProcessLookupError):
                    os.killpg(session.process.pid, signal.SIGKILL)
                with contextlib.suppress(Exception):
                    await session.process.wait()
        if session.master_fd is not None:
            with contextlib.suppress(OSError):
                os.close(session.master_fd)
            session.master_fd = None

    def _parse_output(self, session: AcpLoginSession) -> None:
        text = session.output
        if not session.url:
            match = URL_RE.search(text)
            if match:
                session.url = match.group(0).rstrip(".,;:")
        if not session.device_code and session.provider == AskAiProvider.codex:
            search_region = text[text.find(session.url) + len(session.url) :] if session.url else text
            code_match = DEVICE_CODE_RE.search(search_region)
            if code_match:
                session.device_code = code_match.group(1)
        if "paste" in text.lower() or "code here" in text.lower():
            session.needs_code = True

    async def _finish_login(self, session: AcpLoginSession, rc: int) -> None:
        if rc == 0:
            session.status = "succeeded"
            session.error = None
            logger.info("ACP sign-in succeeded for %s; restarting agent", session.provider.value)
            with contextlib.suppress(Exception):
                await ask_ai_acp.restart()
        else:
            session.status = "failed"
            session.error = f"Sign-in exited with status {rc}."

    async def _watch_broker(self, session: AcpLoginSession) -> None:
        assert session.sock_reader is not None
        try:
            while True:
                remaining = LOGIN_TIMEOUT_SECONDS - (time.monotonic() - session.started_at)
                if remaining <= 0:
                    session.status = "failed"
                    session.error = "Sign-in timed out after 15 minutes."
                    break
                try:
                    raw = await asyncio.wait_for(session.sock_reader.readline(), timeout=min(remaining, 5.0))
                except TimeoutError:
                    continue
                if not raw:
                    if session.status == "running":
                        session.status = "failed"
                        session.error = "ACP broker closed sign-in stream unexpectedly."
                    break
                msg = json.loads(raw.decode("utf-8"))
                event = msg.get("event")
                if event == "output":
                    session.output += _strip_ansi(str(msg.get("data", "")))
                    if len(session.output) > 8000:
                        session.output = session.output[-6000:]
                    self._parse_output(session)
                elif event == "exit":
                    await self._finish_login(session, int(msg.get("code", 1)))
                    break
                elif event == "error":
                    session.status = "failed"
                    session.error = str(msg.get("message", "ACP broker sign-in error"))
                    break
        except asyncio.CancelledError:
            raise
        except Exception as exc:
            logger.exception("ACP broker login watcher error")
            session.status = "failed"
            session.error = str(exc)
        finally:
            await self._cleanup_session(session)

    async def _watch_local(self, session: AcpLoginSession) -> None:
        assert session.process is not None
        try:
            while True:
                if time.monotonic() - session.started_at > LOGIN_TIMEOUT_SECONDS:
                    session.status = "failed"
                    session.error = "Sign-in timed out after 15 minutes."
                    break

                got_data = False
                while session.master_fd is not None:
                    try:
                        chunk = os.read(session.master_fd, 4096)
                        if not chunk:
                            break
                        got_data = True
                        session.output += _strip_ansi(chunk.decode("utf-8", errors="replace"))
                        if len(session.output) > 8000:
                            session.output = session.output[-6000:]
                        self._parse_output(session)
                    except BlockingIOError:
                        break
                    except OSError as exc:
                        if exc.errno in (errno.EIO, errno.EBADF):
                            break
                        raise

                if session.process.returncode is not None:
                    await self._finish_login(session, session.process.returncode)
                    break

                if not got_data:
                    await asyncio.sleep(0.15)
        except asyncio.CancelledError:
            raise
        except Exception as exc:
            logger.exception("ACP local login watcher error")
            session.status = "failed"
            session.error = str(exc)
        finally:
            await self._cleanup_session(session)


acp_login_manager = AcpLoginManager()
