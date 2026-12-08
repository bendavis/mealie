import asyncio
import contextlib
import json
from collections.abc import Awaitable, Callable, Sequence
from pathlib import Path
from typing import Any

from mealie.services.ai.acp_agent import stop_agent

type Json = dict[str, Any]
type AgentMessage = Callable[[str, Json], Awaitable[Json | None]]


class AcpError(Exception):
    pass


class AcpRequestError(AcpError):
    def __init__(self, code: int | None):
        self.code = code


class AcpProcess:
    """Manage one ACP v1 connection over newline-delimited JSON-RPC."""

    def __init__(
        self,
        reader: asyncio.StreamReader,
        writer: asyncio.StreamWriter,
        on_message: AgentMessage,
        child: asyncio.subprocess.Process | None = None,
    ):
        self.stdout = reader
        self.stdin = writer
        self.child = child
        self.on_message = on_message
        self.pending: dict[int, asyncio.Future[Json]] = {}
        self.incoming: dict[int | str, asyncio.Task[None]] = {}
        self.next_id = 0
        self.reader = asyncio.create_task(self._read())

    @classmethod
    async def start(
        cls, command: Sequence[str], cwd: Path, env: dict[str, str], on_message: AgentMessage
    ) -> AcpProcess:
        try:
            child = await asyncio.create_subprocess_exec(
                *command,
                cwd=cwd,
                env=env,
                stdin=asyncio.subprocess.PIPE,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.DEVNULL,
                start_new_session=True,
                limit=4 * 1024 * 1024,
            )
        except OSError as exc:
            raise AcpError("Cannot start the ACP agent") from exc
        assert child.stdout and child.stdin
        return cls(child.stdout, child.stdin, on_message, child)

    @classmethod
    async def connect(cls, address: Path, on_message: AgentMessage) -> AcpProcess:
        try:
            reader, writer = await asyncio.open_unix_connection(address, limit=4 * 1024 * 1024)
        except OSError as exc:
            raise AcpError("Cannot connect to the ACP agent broker") from exc
        return cls(reader, writer, on_message)

    @property
    def running(self) -> bool:
        return not self.reader.done() and (self.child is None or self.child.returncode is None)

    async def request(self, method: str, params: Json, timeout: float = 25) -> Json:
        self.next_id += 1
        request_id = self.next_id
        future = asyncio.get_running_loop().create_future()
        self.pending[request_id] = future
        try:
            async with asyncio.timeout(timeout):
                await self._send({"id": request_id, "method": method, "params": params})
                return await future
        except TimeoutError as exc:
            raise AcpError("The ACP agent timed out") from exc
        finally:
            self.pending.pop(request_id, None)

    async def notify(self, method: str, params: Json) -> None:
        await self._send({"method": method, "params": params})

    async def _send(self, message: Json) -> None:
        stdin = self.stdin
        if stdin.is_closing():
            raise AcpError("The ACP connection is closed")
        try:
            stdin.write(json.dumps({"jsonrpc": "2.0", **message}).encode() + b"\n")
            await stdin.drain()
        except OSError as exc:
            raise AcpError("The ACP connection is closed") from exc

    async def _read(self) -> None:
        try:
            while line := await self.stdout.readline():
                message = json.loads(line)
                if isinstance(message, dict):
                    await self._dispatch(message)
        except OSError, ValueError:
            pass
        finally:
            for future in self.pending.values():
                if not future.done():
                    future.set_exception(AcpError("The ACP connection is closed"))
            for task in self.incoming.values():
                task.cancel()

    async def _dispatch(self, message: Json) -> None:
        request_id = message.get("id")
        method = message.get("method")
        params = message.get("params", {})
        if isinstance(method, str) and isinstance(params, dict):
            if method == "$/cancel_request":
                cancelled_id = params.get("requestId")
                if isinstance(cancelled_id, int | str) and (task := self.incoming.get(cancelled_id)):
                    task.cancel()
            elif isinstance(request_id, int | str):
                self.incoming[request_id] = asyncio.create_task(self._respond(request_id, method, params))
            else:
                await self.on_message(method, params)
        elif isinstance(request_id, int) and (future := self.pending.get(request_id)) and not future.done():
            error = message.get("error")
            result = message.get("result")
            if isinstance(error, dict):
                future.set_exception(AcpRequestError(error.get("code")))
            elif isinstance(result, dict):
                future.set_result(result)
            else:
                future.set_exception(AcpError("The ACP agent sent an invalid response"))

    async def _respond(self, request_id: int | str, method: str, params: Json) -> None:
        try:
            result = await self.on_message(method, params)
            response = (
                {"error": {"code": -32601, "message": "Method not supported"}} if result is None else {"result": result}
            )
        except asyncio.CancelledError:
            response = {"result": {"outcome": {"outcome": "cancelled"}}}
        except Exception:
            response = {"error": {"code": -32603, "message": "Cannot complete the ACP request"}}
        finally:
            self.incoming.pop(request_id, None)
        with contextlib.suppress(AcpError):
            await self._send({"id": request_id, **response})

    async def close(self) -> None:
        self.stdin.close()
        if self.child:
            await stop_agent(self.child)
        self.reader.cancel()
        await asyncio.gather(self.reader, return_exceptions=True)
