import asyncio
import contextlib
import logging
import secrets
import shutil
from collections.abc import AsyncIterator, Awaitable, Callable, Iterator, Sequence
from contextlib import AbstractAsyncContextManager
from dataclasses import dataclass, field
from datetime import datetime
from pathlib import Path
from typing import Literal
from uuid import UUID

from fastapi import HTTPException, UploadFile
from mcp.server.auth.provider import AccessToken
from sqlalchemy import select
from sqlalchemy.orm import Session

from mealie.core.config import PRODUCTION, get_app_dirs, get_app_settings
from mealie.db.db_setup import session_context
from mealie.db.models.server.mcp import AskAiConversation
from mealie.db.models.users.users import User
from mealie.mcp.oauth import SCOPES, ask_ai_provider, ask_ai_provider_for_user
from mealie.mcp.open_food_facts import FOOD_MCP_NAME, FOOD_MCP_PATH
from mealie.schema.ai.mise_ai import (
    AiChatMessage,
    AiChatPermission,
    AiChatRequest,
    AiChatResponse,
    AiChatState,
    AiChatToolCall,
    AiChatToolStatus,
    AskAiProvider,
)
from mealie.schema.user import PrivateUser
from mealie.services.ai.acp_agent import COMMANDS, SOCKET_DIR, agent_environment
from mealie.services.ai.acp_images import prepare_chat_images
from mealie.services.ai.acp_process import AcpError, AcpProcess, AcpRequestError, Json
from mealie.services.household_services.open_food_facts import PRODUCTS_TOOL

logger = logging.getLogger(__name__)
type AgentStatus = Literal["disabled", "starting", "running", "restarting", "unavailable"]
CANCELLED: Json = {"outcome": {"outcome": "cancelled"}}
ASSISTANT_CONTEXT = (
    "You are Mealie's kitchen assistant. Help with recipes, cooking, meal planning, shopping, and freezer inventory. "
    "Use pantry tools to look up stock and to mark foods in stock, low, or out when asked. "
    "When a planned recipe matches freezer items, offer to schedule a pull or buy fresh. "
    "Check the named freezer location and use a dated meal plan entry when scheduling a pull. "
    "Use the Mealie MCP tools for the user's Mealie data. Use web search when needed for public information."
)


@dataclass(frozen=True)
class ChatOwner:
    user_id: UUID
    group_id: UUID
    household_id: UUID

    @classmethod
    def from_user(cls, user: PrivateUser) -> ChatOwner:
        return cls(user.id, user.group_id, user.household_id)

    def conversation(self, db: Session) -> AskAiConversation | None:
        return db.scalar(select(AskAiConversation).where(AskAiConversation.user_id == self.user_id))

    def owns(self, row: AskAiConversation, provider: AskAiProvider) -> bool:
        return row.group_id == self.group_id and row.household_id == self.household_id and row.provider == provider


@dataclass
class Permission:
    view: AiChatPermission
    answered: asyncio.Future[bool]


@dataclass
class Turn:
    owner: ChatOwner
    message: AiChatMessage
    provider: AskAiProvider
    tokens_valid_after: datetime | None
    permission: Permission | None = None
    chunks: list[str] = field(default_factory=list)
    tools: dict[str, Json] = field(default_factory=dict)
    # Agents may request several tool permissions at once. They wait for one prompt at a time, and the user's
    # answer for a tool applies to the rest of the turn, so 50 parallel calls ask once instead of failing.
    permission_lock: asyncio.Lock = field(default_factory=asyncio.Lock)
    permission_answers: dict[str, bool] = field(default_factory=dict)

    def tool_calls(self) -> list[AiChatToolCall]:
        calls = []
        for tool_id, tool in self.tools.items():
            title = next(
                (
                    value.strip()
                    for key in ("title", "name")
                    if isinstance(value := tool.get(key), str) and value.strip()
                ),
                None,
            )
            status = tool.get("status")
            calls.append(
                AiChatToolCall(
                    id=tool_id,
                    title=title,
                    status=(
                        AiChatToolStatus(status)
                        if isinstance(status, str) and status in AiChatToolStatus
                        else AiChatToolStatus.pending
                    ),
                )
            )
        return calls

    def tool_calls(self) -> list[AiChatToolCall]:
        calls = []
        for tool_id, tool in self.tools.items():
            title = next(
                (
                    value.strip()
                    for key in ("title", "name")
                    if isinstance(value := tool.get(key), str) and value.strip()
                ),
                None,
            )
            status = tool.get("status")
            calls.append(
                AiChatToolCall(
                    id=tool_id,
                    title=title,
                    status=(
                        AiChatToolStatus(status)
                        if isinstance(status, str) and status in AiChatToolStatus
                        else AiChatToolStatus.pending
                    ),
                )
            )
        return calls


@dataclass
class AgentSession:
    id: str
    token: str


def _record(value: object) -> Json:
    return value if isinstance(value, dict) else {}


def permission_tool(tool_call: Json) -> tuple[Literal["mcp", "web_search"], str] | None:
    from mealie.mcp.tools import TOOL_SCOPES

    kind = tool_call.get("kind")
    meta = _record(tool_call.get("_meta"))
    claude = _record(meta.get("claudeCode"))
    # codex-acp marks its MCP tool calls and then asks for approval with kind "execute", so trust rawInput for those.
    mcp_call = meta.get("is_mcp_tool_call") is True
    raw = (
        _record(tool_call.get("rawInput"))
        if mcp_call or kind not in ("execute", "delete", "move", "read", "edit")
        else {}
    )
    name = claude.get("toolName") or tool_call.get("name") or raw.get("toolName")
    server = claude.get("mcpServer") or raw.get("server")
    if isinstance(name, str) and name.startswith("mcp__mealie__"):
        name = name.removeprefix("mcp__mealie__")
        server = "mealie"
    if server == "mealie":
        name = name or raw.get("tool")
        if isinstance(name, str) and name in TOOL_SCOPES:
            return "mcp", name
    if name == f"mcp__{FOOD_MCP_NAME}__{PRODUCTS_TOOL}" or (
        server == FOOD_MCP_NAME and (name or raw.get("tool")) == PRODUCTS_TOOL
    ):
        return "mcp", "Open Food Facts product lookup"
    if kind == "search" and (
        name in ("WebSearch", "web_search", "search_web", "google_search")
        or raw.get("type") in ("webSearch", "web_search")
    ):
        return "web_search", "Web search"
    return None


def configuration_error(provider: AskAiProvider) -> str | None:
    if provider == AskAiProvider.api:
        return None
    if get_app_settings().WORKERS != 1:
        return "Set UVICORN_WORKERS=1 and WORKER_PER_CORE=1 to use Ask AI with ACP."
    if PRODUCTION:
        if not (SOCKET_DIR / f"{provider.value}.sock").is_socket():
            return "The ACP agent broker is unavailable. Start the image with its default entrypoint."
    elif shutil.which(COMMANDS[provider.value][0]) is None:
        return f"The {provider.value} ACP agent is not installed."
    return None


def agent_home(provider: AskAiProvider) -> Path:
    root = get_app_settings().ACP_HOME
    if root is None:
        root = Path("/var/lib/mealie-acp") if PRODUCTION else get_app_dirs().DATA_DIR / "acp"
    return root.absolute() / provider.value


class AskAiAcp:
    def __init__(self) -> None:
        self.provider = AskAiProvider.api
        self.process: AcpProcess | None = None
        self.capabilities: Json = {}
        self.sessions: dict[ChatOwner, AgentSession] = {}
        self.turns: dict[UUID, Turn] = {}
        self.mcp_tokens: dict[str, tuple[ChatOwner, AskAiProvider]] = {}
        self.process_lock = asyncio.Lock()
        self.status: AgentStatus = "disabled"
        self.mcp_url: str | None = None
        self.open_mcp: Callable[[], Awaitable[str]] | None = None

    @contextlib.asynccontextmanager
    async def supervise(self, mcp_listener: Callable[[], AbstractAsyncContextManager[str]]) -> AsyncIterator[None]:
        # A new app lifespan can run on a different event loop.
        self.process_lock = asyncio.Lock()
        async with contextlib.AsyncExitStack() as resources:

            async def open_mcp() -> str:
                return await resources.enter_async_context(mcp_listener())

            self.open_mcp = open_mcp
            monitor = asyncio.create_task(self._monitor())
            try:
                yield
            finally:
                monitor.cancel()
                with contextlib.suppress(asyncio.CancelledError):
                    await monitor
                await self._disconnect()
                self.mcp_url = None
                self.open_mcp = None

    async def _monitor(self) -> None:
        delay = 3
        while True:
            try:
                with session_context() as db:
                    provider = ask_ai_provider(db)
                await self._ensure(provider)
                delay = 3
            except AcpError:
                delay = min(delay * 2, 60)
            except Exception:
                logger.exception("Cannot check the Ask AI ACP agent")
                delay = min(delay * 2, 60)
            await asyncio.sleep(delay)

    async def _disconnect(self) -> None:
        process, self.process = self.process, None
        self.sessions.clear()
        self.mcp_tokens.clear()
        self.capabilities = {}
        if process:
            await process.close()

    async def _ensure(self, provider: AskAiProvider) -> AcpProcess | None:
        async with self.process_lock:
            if provider == self.provider and self.process and self.process.running:
                return self.process
            await self._disconnect()
            self.provider = provider
            if provider == AskAiProvider.api:
                self.status = "disabled"
                return None
            if error := configuration_error(provider):
                self.status = "unavailable"
                raise AcpError(error)
            self.status = "starting"
            try:
                if self.mcp_url is None:
                    if self.open_mcp is None:
                        raise AcpError("The Ask AI service is not running")
                    self.mcp_url = await self.open_mcp()
                process = await self._start(provider)
            except OSError as exc:
                self.status = "unavailable"
                raise AcpError("Cannot start the private Ask AI MCP endpoint") from exc
            except AcpError:
                self.status = "restarting"
                raise
            self.status = "running"
            return process

    async def _start(self, provider: AskAiProvider) -> AcpProcess:
        if PRODUCTION:
            process = await AcpProcess.connect(SOCKET_DIR / f"{provider.value}.sock", self._on_message)
        else:
            try:
                cwd, env = agent_environment(agent_home(provider), provider.value)
            except OSError as exc:
                raise AcpError("Cannot prepare the ACP agent directory") from exc
            process = await AcpProcess.start(COMMANDS[provider.value], cwd, env, self._on_message)
        try:
            initialized = await process.request(
                "initialize",
                {
                    "protocolVersion": 1,
                    "clientCapabilities": {},
                    "clientInfo": {"name": "mealie", "version": "1"},
                },
            )
            if initialized.get("protocolVersion") != 1:
                raise AcpError("The agent does not support ACP v1")
        except BaseException:
            await process.close()
            raise
        self.capabilities = _record(initialized.get("agentCapabilities"))
        self.process = process
        logger.info("Ask AI ACP agent initialized (%s)", provider)
        return process

    async def restart(self) -> None:
        async with self.process_lock:
            await self._disconnect()
            self.status = "starting"
        with session_context() as db:
            provider = ask_ai_provider(db)
        with contextlib.suppress(AcpError):
            await self._ensure(provider)

    def agent_status(self, provider: AskAiProvider) -> AgentStatus:
        if provider == AskAiProvider.api:
            return "disabled"
        if configuration_error(provider):
            return "unavailable"
        if self.provider != provider:
            return "starting"
        if self.status == "running" and self.process and not self.process.running:
            return "restarting"
        return self.status

    @contextlib.contextmanager
    def _mcp_access(self, token: str, owner: ChatOwner, provider: AskAiProvider) -> Iterator[None]:
        self.mcp_tokens[token] = (owner, provider)
        try:
            yield
        finally:
            self.mcp_tokens.pop(token, None)

    def _turn(self, owner: ChatOwner) -> Turn | None:
        turn = self.turns.get(owner.user_id)
        return turn if turn and turn.owner == owner else None

    def _supports_images(self, provider: AskAiProvider) -> bool:
        return (
            provider == self.provider
            and self.process is not None
            and self.process.running
            and _record(self.capabilities.get("promptCapabilities")).get("image") is True
        )

    def mcp_access_token(self, token: str) -> AccessToken | None:
        grant = self.mcp_tokens.get(token)
        if grant is None:
            return None
        owner, provider = grant
        turn = self._turn(owner)
        if turn is None:
            return None
        with session_context() as db:
            if provider != ask_ai_provider_for_user(db, owner.user_id, owner.household_id):
                return None
            user = db.get(User, owner.user_id)
            if (
                not user
                or user.locked_at
                or user.household_id != owner.household_id
                or user.group_id != owner.group_id
                or user.tokens_valid_after != turn.tokens_valid_after
            ):
                return None
        return AccessToken(
            token=token,
            client_id="mealie-ask-ai",
            scopes=list(SCOPES),
            subject=str(owner.user_id),
            claims={"household_id": str(owner.household_id), "ask_ai_provider": provider.value},
        )

    def state(self, user: PrivateUser, provider: AskAiProvider) -> AiChatState:
        if provider == AskAiProvider.api:
            return AiChatState(provider=provider)
        owner = ChatOwner.from_user(user)
        with session_context() as db:
            row = owner.conversation(db)
            messages = (
                [AiChatMessage.model_validate(item) for item in row.messages]
                if row and owner.owns(row, provider)
                else []
            )
        turn = self._turn(owner)
        if turn and turn.provider != provider:
            turn = None
        if turn:
            messages.append(turn.message)
        return AiChatState(
            provider=provider,
            messages=messages,
            busy=turn is not None,
            permission=turn.permission.view if turn and turn.permission else None,
            active_tool_calls=turn.tool_calls() if turn else [],
            supports_images=self._supports_images(provider),
        )

    async def reset(self, user: PrivateUser) -> None:
        owner = ChatOwner.from_user(user)
        if owner.user_id in self.turns:
            raise HTTPException(409, "Wait for the current Ask AI message to finish.")
        agent_session = self.sessions.pop(owner, None)
        with session_context() as db:
            if row := owner.conversation(db):
                db.delete(row)
                db.commit()
        if agent_session and self.process and "close" in _record(self.capabilities.get("sessionCapabilities")):
            with contextlib.suppress(AcpError):
                await self.process.request("session/close", {"sessionId": agent_session.id}, timeout=5)

    def answer_permission(self, user: PrivateUser, permission_id: str, allow: bool) -> None:
        turn = self._turn(ChatOwner.from_user(user))
        permission = turn.permission if turn and turn.provider == self.provider else None
        if not permission or permission.view.id != permission_id or permission.answered.done():
            raise HTTPException(404, "This Ask AI permission request has expired.")
        permission.answered.set_result(allow)

    async def _on_message(self, method: str, params: Json) -> Json | None:
        if method not in {"session/update", "session/request_permission"}:
            return None
        session_id = params.get("sessionId")
        turn = next((self._turn(owner) for owner, session in self.sessions.items() if session.id == session_id), None)
        if method == "session/request_permission":
            return await self._permission(turn, params)
        if turn is None:
            return None
        update = _record(params.get("update"))
        content = _record(update.get("content"))
        if update.get("sessionUpdate") == "agent_message_chunk" and content.get("type") == "text":
            if isinstance(chunk := content.get("text"), str):
                turn.chunks.append(chunk)
        elif update.get("sessionUpdate") in ("tool_call", "tool_call_update"):
            if isinstance(tool_id := update.get("toolCallId"), str) and tool_id:
                turn.tools.setdefault(tool_id, {}).update(
                    {key: value for key, value in update.items() if value is not None}
                )
        return None

    async def _permission(self, turn: Turn | None, params: Json) -> Json:
        tool = _record(params.get("toolCall"))
        options = params.get("options")
        if not isinstance(options, list):
            return CANCELLED
        ids = {
            option["kind"]: option["optionId"]
            for option in options
            if isinstance(option, dict)
            and isinstance(option.get("kind"), str)
            and isinstance(option.get("optionId"), str)
        }

        def select_option(kind: str) -> Json:
            return {"outcome": {"outcome": "selected", "optionId": ids[kind]}} if kind in ids else CANCELLED

        if turn is None or "allow_once" not in ids:
            logger.info("Ask AI rejected a tool permission request outside an active turn or without allow_once")
            return select_option("reject_once")
        tool_id = tool.get("toolCallId")
        known_tool = turn.tools.get(tool_id, {}) if isinstance(tool_id, str) else {}
        meta = {**_record(known_tool.get("_meta")), **_record(tool.get("_meta"))}
        permitted = permission_tool({**known_tool, **tool, "_meta": meta})
        if permitted is None:
            logger.info(
                "Ask AI rejected a tool it may not use: %s (kind %s)",
                known_tool.get("title") or tool.get("title") or tool_id or "unnamed tool",
                tool.get("kind") or known_tool.get("kind"),
            )
            return select_option("reject_once")
        kind, title = permitted
        async with turn.permission_lock:
            if title not in turn.permission_answers:
                permission = Permission(
                    AiChatPermission(id=secrets.token_urlsafe(16), kind=kind, title=title),
                    asyncio.get_running_loop().create_future(),
                )
                turn.permission = permission
                try:
                    turn.permission_answers[title] = await asyncio.wait_for(permission.answered, timeout=90)
                except TimeoutError:
                    logger.info("Ask AI rejected %s: the permission prompt timed out", title)
                    turn.permission_answers[title] = False
                finally:
                    turn.permission = None
            allow = turn.permission_answers[title]
        if not allow:
            logger.info("Ask AI rejected %s: it is not allowed for this reply", title)
        return select_option("allow_once" if allow else "reject_once")

    async def _session(self, process: AcpProcess, owner: ChatOwner, provider: AskAiProvider) -> AgentSession:
        if existing := self.sessions.get(owner):
            return existing
        with session_context() as db:
            row = owner.conversation(db)
            saved_id = row.session_id if row and owner.owns(row, provider) else None

        token = secrets.token_urlsafe(32)
        assert self.mcp_url is not None
        params: Json = {
            "cwd": str(agent_home(provider) / "workspace"),
            "mcpServers": [
                {
                    "type": "http",
                    "name": "mealie",
                    "url": self.mcp_url,
                    "headers": [{"name": "Authorization", "value": f"Bearer {token}"}],
                },
                {
                    "type": "http",
                    "name": FOOD_MCP_NAME,
                    "url": self.mcp_url.removesuffix("/mcp") + FOOD_MCP_PATH,
                    "headers": [{"name": "Authorization", "value": f"Bearer {token}"}],
                },
            ],
        }
        if provider == AskAiProvider.claude:
            params["_meta"] = {
                "claudeCode": {
                    "options": {
                        "allowDangerouslySkipPermissions": False,
                        "permissionMode": "default",
                        "settings": {
                            "permissions": {
                                "deny": [
                                    "Bash",
                                    "Read",
                                    "Edit",
                                    "Write",
                                    "Glob",
                                    "Grep",
                                    "Agent",
                                    "WebFetch",
                                ],
                            },
                        },
                    }
                }
            }
        with self._mcp_access(token, owner, provider):
            if saved_id:
                if "resume" in _record(self.capabilities.get("sessionCapabilities")):
                    method = "session/resume"
                elif self.capabilities.get("loadSession"):
                    method = "session/load"
                else:
                    raise HTTPException(409, "Start a new chat to continue with this ACP agent.")
                await process.request(method, {**params, "sessionId": saved_id})
                session_id = saved_id
            else:
                session_id = (await process.request("session/new", params)).get("sessionId")
                if not isinstance(session_id, str) or not session_id or len(session_id) > 255:
                    raise AcpError("The ACP agent did not return a session ID")
                with session_context() as db:
                    if old_row := owner.conversation(db):
                        db.delete(old_row)
                        db.flush()
                    db.add(
                        AskAiConversation(
                            user_id=owner.user_id,
                            group_id=owner.group_id,
                            household_id=owner.household_id,
                            provider=provider,
                            session_id=session_id,
                            messages=[],
                        )
                    )
                    db.commit()

        agent_session = AgentSession(session_id, token)
        self.sessions[owner] = agent_session
        return agent_session

    async def chat(
        self,
        user: PrivateUser,
        provider: AskAiProvider,
        req: AiChatRequest,
        uploads: Sequence[UploadFile] = (),
    ) -> AiChatResponse:
        owner = ChatOwner.from_user(user)
        if owner.user_id in self.turns:
            raise HTTPException(409, "An Ask AI message is already running.")
        if not req.message.strip() and not uploads:
            raise HTTPException(422, "Enter a message for Ask AI.")
        user_message = AiChatMessage(role="user", text=req.message)
        turn = self.turns[owner.user_id] = Turn(owner, user_message, provider, user.tokens_valid_after)
        try:
            process = await self._ensure(provider)
            if process is None or self.mcp_url is None:
                raise AcpError("The ACP agent is not available")
            if uploads and not self._supports_images(provider):
                raise HTTPException(422, "This Ask AI agent does not support photo attachments.")
            images = await prepare_chat_images(uploads)
            user_message.attachments = [image.name for image in images]
            agent_session = await self._session(process, owner, provider)
            context = req.context.model_dump_json(exclude_defaults=True)
            text = req.message if req.message.strip() else "Please help me with the attached photos."
            prompt = [
                {
                    "type": "text",
                    "text": f"{ASSISTANT_CONTEXT}\nMealie screen context: {context}\n\nUser message:\n{text}",
                }
            ]
            prompt.extend({"type": "image", "mimeType": "image/jpeg", "data": image.data} for image in images)
            with self._mcp_access(agent_session.token, owner, provider):
                try:
                    await process.request(
                        "session/prompt", {"sessionId": agent_session.id, "prompt": prompt}, timeout=240
                    )
                except AcpRequestError:
                    raise
                except AcpError, asyncio.CancelledError:
                    with contextlib.suppress(AcpError, TimeoutError):
                        await asyncio.wait_for(process.notify("session/cancel", {"sessionId": agent_session.id}), 1)
                    async with self.process_lock:
                        if self.process is process:
                            await self._disconnect()
                            self.status = "restarting"
                    raise
            reply = "".join(turn.chunks)
            if not reply:
                raise AcpError("The ACP agent returned no reply")
            tool_calls = turn.tool_calls()
            assistant = AiChatMessage(role="assistant", text=reply, tool_calls=tool_calls)
            with session_context() as db:
                row = owner.conversation(db)
                if row and owner.owns(row, provider) and row.session_id == agent_session.id:
                    row.messages = [
                        *row.messages,
                        user_message.model_dump(mode="json", exclude_defaults=True),
                        assistant.model_dump(mode="json", by_alias=False, exclude_defaults=True),
                    ]
                    db.commit()
            return AiChatResponse(reply=reply, tool_calls=tool_calls)
        except AcpRequestError as exc:
            if exc.code == -32000:
                raise HTTPException(503, "Ask a site administrator to sign in to the ACP agent.") from exc
            raise HTTPException(
                502, "The ACP agent rejected the request. Start a new chat if the problem continues."
            ) from exc
        except AcpError as exc:
            raise HTTPException(503, str(exc)) from exc
        finally:
            self.turns.pop(owner.user_id, None)


ask_ai_acp = AskAiAcp()
