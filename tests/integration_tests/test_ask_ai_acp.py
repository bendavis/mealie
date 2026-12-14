import os
import sys
from concurrent.futures import ThreadPoolExecutor
from io import BytesIO
from pathlib import Path
from textwrap import dedent
from time import monotonic, sleep

from fastapi.testclient import TestClient
from PIL import Image
from pytest import MonkeyPatch, fixture, mark

from mealie.core.config import get_app_settings
from mealie.schema.ai.mise_ai import AiChatRequest, AiChatResponse
from mealie.services.ai import ask_ai_acp
from mealie.services.ai.mise_ai_service import MiseAiService
from mealie.services.household_services.open_food_facts import OpenFoodFactsService
from tests.utils import TestUser, api_routes

CHAT = api_routes.ai_chat
SETTINGS = api_routes.admin_mcp


@fixture
def fake_acp(tmp_path: Path, monkeypatch: MonkeyPatch) -> None:
    agent = tmp_path / "codex-acp"
    agent.write_text(
        f"#!{sys.executable}\n"
        + dedent("""
        import json
        import base64
        import os
        import sys
        import urllib.request
        import uuid
        from pathlib import Path

        assert "ANTHROPIC_API_KEY" not in os.environ
        assert "CLAUDE_CODE_OAUTH_TOKEN" not in os.environ
        assert "OPENAI_API_KEY" not in os.environ
        assert "GOOGLE_API_KEY" not in os.environ

        sessions = {}

        def send(**message):
            print(json.dumps({"jsonrpc": "2.0", **message}), flush=True)

        def call_mcp(server, name, arguments=None):
            headers = {header["name"]: header["value"] for header in server["headers"]}
            headers.update({
                "Accept": "application/json, text/event-stream",
                "Content-Type": "application/json",
                "MCP-Protocol-Version": "2026-07-28",
                "Mcp-Method": "tools/call",
                "Mcp-Name": name,
            })
            data = {
                "jsonrpc": "2.0",
                "id": 1,
                "method": "tools/call",
                "params": {
                    "name": name,
                    "arguments": arguments or {},
                    "_meta": {
                        "io.modelcontextprotocol/protocolVersion": "2026-07-28",
                        "io.modelcontextprotocol/clientCapabilities": {},
                        "io.modelcontextprotocol/clientInfo": {"name": "Test Agent", "version": "1"},
                    },
                },
            }
            request = urllib.request.Request(server["url"], json.dumps(data).encode(), headers)
            with urllib.request.urlopen(request) as response:
                result = json.load(response)["result"]
            return json.loads(result["content"][0]["text"])

        def ask(session_id, tool_call):
            send(id="permission", method="session/request_permission", params={
                "sessionId": session_id,
                "toolCall": tool_call,
                "options": [
                    {"optionId": "yes", "kind": "allow_once"},
                    {"optionId": "no", "kind": "reject_once"},
                ],
            })
            return json.loads(sys.stdin.readline())["result"]["outcome"]["optionId"]

        def update_tool(session_id, event, tool_id, **fields):
            send(method="session/update", params={
                "sessionId": session_id,
                "update": {"sessionUpdate": event, "toolCallId": tool_id, **fields},
            })

        for line in sys.stdin:
            message = json.loads(line)
            method, params = message["method"], message["params"]
            if method == "initialize":
                result = {
                    "protocolVersion": 1,
                    "agentCapabilities": {
                        "sessionCapabilities": {"resume": {}},
                        "promptCapabilities": {"image": not Path(__file__).with_name("no-images").exists()},
                    },
                }
            elif method in ("session/new", "session/resume"):
                assert Path.cwd() == Path(params["cwd"])
                mealie, food_facts = params["mcpServers"]
                assert mealie["name"] == "mealie"
                assert food_facts["name"] == "openfoodfacts"
                assert food_facts["headers"] == mealie["headers"]
                assert food_facts["url"].endswith("/open-food-facts")
                session_id = params["sessionId"] if method == "session/resume" else str(uuid.uuid4())
                profile = call_mcp(mealie, "get_profile")
                sessions[session_id] = (profile["id"], food_facts)
                result = {"sessionId": session_id}
            elif method == "session/prompt":
                session_id = params["sessionId"]
                state = Path(session_id)
                count = int(state.read_text()) + 1 if state.exists() else 1
                state.write_text(str(count))
                profile_id, food_facts = sessions[session_id]
                reply = f"{profile_id} turn {count}"
                if params["prompt"][0]["text"].endswith("Look up a barcode"):
                    assert ask(session_id, {"kind": "other", "name": "mcp__openfoodfacts__get_products"}) == "yes"
                    product = call_mcp(food_facts, "get_products", {"barcodes": ["0012345678905"]})
                    reply = product["name"]
                if params["prompt"][0]["text"].endswith("Ask for permission"):
                    assert ask(session_id, {"kind": "execute", "title": "Run shell"}) == "no"
                    update_tool(
                        session_id, "tool_call", "search", title="Search recipes", kind="other",
                        _meta={"claudeCode": {"toolName": "mcp__mealie__search_recipes"}},
                    )
                    update_tool(session_id, "tool_call", "pantry", name="get_pantry")
                    update_tool(session_id, "tool_call_update", "pantry", status="in_progress")
                    assert ask(session_id, {"toolCallId": "search"}) == "yes"
                    update_tool(
                        session_id, "tool_call_update", "search", status="completed",
                        rawOutput={"recipe": "Tool output stays internal"},
                    )
                    update_tool(session_id, "tool_call_update", "pantry", status="failed", name=None)
                if params["prompt"][0]["text"].endswith("Ask in parallel"):
                    # The shape codex-acp uses: an MCP tool call, then an approval with kind "execute".
                    for index in range(3):
                        update_tool(
                            session_id, "tool_call", f"pantry-{index}", title="mealie: set_pantry_stock_status",
                            status="pending", _meta={"is_mcp_tool_call": True},
                            rawInput={"server": "mealie", "tool": "set_pantry_stock_status", "arguments": {}},
                        )
                    for index in range(3):
                        send(id=f"parallel-{index}", method="session/request_permission", params={
                            "sessionId": session_id,
                            "toolCall": {"toolCallId": f"pantry-{index}", "kind": "execute", "status": "pending"},
                            "options": [
                                {"optionId": "allow_once", "name": "Allow", "kind": "allow_once"},
                                {"optionId": "cancel", "name": "Cancel", "kind": "reject_once"},
                            ],
                        })
                    answers = [json.loads(sys.stdin.readline()) for _ in range(3)]
                    reply = " ".join(
                        answer["result"]["outcome"]["optionId"] for answer in sorted(answers, key=lambda a: a["id"])
                    )
                if params["prompt"][0]["text"].endswith("Please help me with the attached photos."):
                    photos = params["prompt"][1:]
                    assert len(photos) == 2
                    for photo in photos:
                        assert photo["type"] == "image"
                        assert photo["mimeType"] == "image/jpeg"
                        assert base64.b64decode(photo["data"]).hex().startswith("ffd8ff")
                    reply = f"Received {len(photos)} photos"
                send(method="session/update", params={
                    "sessionId": session_id,
                    "update": {
                        "sessionUpdate": "agent_message_chunk",
                        "content": {"type": "text", "text": reply},
                    },
                })
                result = {"stopReason": "end_turn"}
            else:
                raise AssertionError(method)
            send(id=message["id"], result=result)
        """)
    )
    agent.chmod(0o700)
    monkeypatch.setattr(ask_ai_acp, "PRODUCTION", False)
    monkeypatch.setattr(get_app_settings(), "ACP_HOME", tmp_path / "agent-data")
    monkeypatch.setenv("PATH", f"{tmp_path}:/usr/bin:/bin:{os.environ['PATH']}")
    for variable in ("ANTHROPIC_API_KEY", "CLAUDE_CODE_OAUTH_TOKEN", "OPENAI_API_KEY", "GOOGLE_API_KEY"):
        monkeypatch.setenv(variable, "test-value-do-not-forward")


def test_ask_ai_acp_permission_scope_restart_and_reset(
    fake_acp: None,
    admin_token: dict[str, str],
    user_token: dict[str, str],
    unique_user: TestUser,
    mcp_client: TestClient,
    monkeypatch: MonkeyPatch,
) -> None:
    async def api_reply(_: MiseAiService, req: AiChatRequest) -> AiChatResponse:
        return AiChatResponse(reply=f"API: {req.message}")

    client = mcp_client
    monkeypatch.setattr(MiseAiService, "chat", api_reply)
    settings = client.put(
        SETTINGS, headers=admin_token, json={"enabled": False, "ask_ai_provider": "codex", "acp_owner_only": False}
    )
    assert settings.status_code == 200, settings.text
    assert settings.json()["acp_scope_configured"]
    assert not settings.json()["acp_owner_only"]
    try:
        assert client.get("/mcp", headers=user_token).status_code == 404
        assert client.put(SETTINGS, headers=unique_user.token, json={"ask_ai_provider": "api"}).status_code == 403
        assert client.get(CHAT, headers=unique_user.token).json()["provider"] == "api"
        assert client.get(CHAT, headers=user_token).json()["provider"] == "codex"
        other_chat = client.post(CHAT, headers=unique_user.token, json={"message": "Hello"})
        assert other_chat.status_code == 200
        assert other_chat.json()["reply"] == "API: Hello"
        member_id = client.get(api_routes.users_self, headers=user_token).json()["id"]
        assert client.get(CHAT, headers=user_token).json()["messages"] == []
        with ThreadPoolExecutor(max_workers=1) as pool:
            send = pool.submit(client.post, CHAT, headers=user_token, json={"message": "Ask for permission"})
            deadline = monotonic() + 10
            while monotonic() < deadline and not send.done():
                chat_state = client.get(CHAT, headers=user_token).json()
                permission = chat_state["permission"]
                if permission:
                    assert permission["kind"] == "mcp"
                    assert chat_state["activeToolCalls"] == [
                        {"id": "search", "title": "Search recipes", "status": "pending"},
                        {"id": "pantry", "title": "get_pantry", "status": "in_progress"},
                    ]
                    admin_state = client.get(CHAT, headers=admin_token).json()
                    assert admin_state["permission"] is None
                    assert admin_state["activeToolCalls"] == []
                    url = api_routes.ai_chat_permissions_permission_id(permission["id"])
                    assert client.post(url, headers=admin_token, json={"allow": True}).status_code == 404
                    assert client.post(url, headers=user_token, json={"allow": True}).status_code == 204
                    break
                sleep(0.05)
            else:
                send.cancel()
                raise AssertionError("The ACP agent did not request the Mealie tool permission")

            response = send.result(timeout=10)
            assert response.status_code == 200, response.text
            assert response.json()["reply"] == f"{member_id} turn 1"
            assert response.json()["toolCalls"] == [
                {"id": "search", "title": "Search recipes", "status": "completed"},
                {"id": "pantry", "title": "get_pantry", "status": "failed"},
            ]
            chat_state = client.get(CHAT, headers=user_token).json()
            assert chat_state["activeToolCalls"] == []
            assert chat_state["messages"][0]["toolCalls"] == []
            assert chat_state["messages"][1]["toolCalls"] == response.json()["toolCalls"]

        restart = client.post(api_routes.admin_mcp_ask_ai_restart, headers=admin_token)
        assert restart.json()["acp_status"] == "running"
        followup = client.post(CHAT, headers=user_token, json={"message": "Follow up"})
        assert followup.status_code == 200, followup.text
        assert followup.json()["reply"] == f"{member_id} turn 2"
        assert followup.json()["toolCalls"] == []
        messages = client.get(CHAT, headers=user_token).json()["messages"]
        assert len(messages) == 4
        assert messages[1]["toolCalls"] == response.json()["toolCalls"]
        assert client.get(CHAT, headers=admin_token).json()["messages"] == []

        settings = client.put(SETTINGS, headers=admin_token, json={"acp_owner_only": True})
        assert settings.status_code == 200 and settings.json()["acp_owner_only"]
        assert client.get(CHAT, headers=admin_token).json()["provider"] == "codex"
        assert client.get(CHAT, headers=user_token).json()["provider"] == "api"
        assert client.get(CHAT, headers=unique_user.token).json()["provider"] == "api"
        assert client.post(CHAT, headers=user_token, json={"message": "Hello"}).json()["reply"] == "API: Hello"

        settings = client.put(SETTINGS, headers=admin_token, json={"acp_owner_only": False})
        assert settings.status_code == 200 and not settings.json()["acp_owner_only"]
        assert client.delete(CHAT, headers=user_token).status_code == 204
        assert client.get(CHAT, headers=user_token).json()["messages"] == []
        new_chat = client.post(CHAT, headers=user_token, json={"message": "Hello"})
        assert new_chat.json()["reply"] == f"{member_id} turn 1"
    finally:
        client.put(SETTINGS, headers=admin_token, json={"acp_owner_only": False})
        client.delete(CHAT, headers=user_token)
        client.put(SETTINGS, headers=admin_token, json={"ask_ai_provider": "api"})


@mark.parametrize("allow", [True, False])
def test_ask_ai_acp_parallel_permissions_ask_once(
    fake_acp: None, admin_token: dict[str, str], user_token: dict[str, str], mcp_client: TestClient, allow: bool
) -> None:
    client = mcp_client
    settings = client.put(
        SETTINGS, headers=admin_token, json={"enabled": False, "ask_ai_provider": "codex", "acp_owner_only": False}
    )
    assert settings.status_code == 200, settings.text
    try:
        start = client.post(api_routes.admin_mcp_ask_ai_restart, headers=admin_token)
        assert start.json()["acp_status"] == "running"
        prompts: set[str] = set()
        with ThreadPoolExecutor(max_workers=1) as pool:
            send = pool.submit(client.post, CHAT, headers=user_token, json={"message": "Ask in parallel"})
            deadline = monotonic() + 10
            while monotonic() < deadline and not send.done():
                permission = client.get(CHAT, headers=user_token).json()["permission"]
                if permission and permission["id"] not in prompts:
                    assert permission["title"] == "set_pantry_stock_status"
                    prompts.add(permission["id"])
                    url = api_routes.ai_chat_permissions_permission_id(permission["id"])
                    assert client.post(url, headers=user_token, json={"allow": allow}).status_code == 204
                sleep(0.05)
            response = send.result(timeout=10)
        assert response.status_code == 200, response.text
        assert response.json()["reply"] == " ".join(["allow_once" if allow else "cancel"] * 3)
        assert len(prompts) == 1
    finally:
        client.delete(CHAT, headers=user_token)
        client.put(SETTINGS, headers=admin_token, json={"ask_ai_provider": "api"})


def test_ask_ai_photo_attachments(
    fake_acp: None,
    admin_token: dict[str, str],
    user_token: dict[str, str],
    unique_user: TestUser,
    mcp_client: TestClient,
    tmp_path: Path,
) -> None:
    def picture(fmt: str) -> bytes:
        output = BytesIO()
        Image.new("RGB", (16, 16), "orange").save(output, fmt)
        return output.getvalue()

    def send_photos(token: dict[str, str], files: list[tuple[str, tuple[str, bytes, str]]]):
        return mcp_client.post(
            api_routes.ai_chat_images, headers=token, data={"payload": '{"message":""}'}, files=files
        )

    photos = [
        ("images", ("dinner.png", picture("PNG"), "image/png")),
        ("images", ("dessert.jpg", picture("JPEG"), "image/jpeg")),
    ]
    settings = mcp_client.put(
        SETTINGS, headers=admin_token, json={"enabled": False, "ask_ai_provider": "codex", "acp_owner_only": False}
    )
    assert settings.status_code == 200
    try:
        start = mcp_client.post(api_routes.admin_mcp_ask_ai_restart, headers=admin_token)
        assert start.json()["acp_status"] == "running"
        assert mcp_client.get(CHAT, headers=user_token).json()["supportsImages"]
        assert not mcp_client.get(CHAT, headers=unique_user.token).json()["supportsImages"]
        assert send_photos(unique_user.token, photos).status_code == 422
        assert send_photos(user_token, photos * 2).status_code == 422
        assert send_photos(user_token, [("images", ("invalid.png", b"<svg/>", "image/png"))]).status_code == 422
        sent = send_photos(user_token, photos)
        assert sent.status_code == 200, sent.text
        assert sent.json()["reply"] == "Received 2 photos"
        history = mcp_client.get(CHAT, headers=user_token).json()["messages"]
        assert history[0] == {
            "role": "user",
            "text": "",
            "toolCalls": [],
            "attachments": ["dinner.png", "dessert.jpg"],
        }
        assert mcp_client.get(CHAT, headers=admin_token).json()["messages"] == []

        (tmp_path / "no-images").touch()
        restart = mcp_client.post(api_routes.admin_mcp_ask_ai_restart, headers=admin_token)
        assert restart.json()["acp_status"] == "running"
        state = mcp_client.get(CHAT, headers=user_token).json()
        assert state["messages"] == history
        assert not state["supportsImages"]
        assert send_photos(user_token, photos).status_code == 422
    finally:
        mcp_client.delete(CHAT, headers=user_token)
        mcp_client.put(SETTINGS, headers=admin_token, json={"ask_ai_provider": "api"})


def test_ask_ai_acp_can_call_open_food_facts(
    fake_acp: None,
    admin_token: dict[str, str],
    user_token: dict[str, str],
    mcp_client: TestClient,
    monkeypatch: MonkeyPatch,
) -> None:
    async def get_products(arguments: dict) -> dict[str, str]:
        assert arguments == {"barcodes": ["0012345678905"]}
        return {"name": "Fixture Oats"}

    monkeypatch.setattr(OpenFoodFactsService, "get_products", staticmethod(get_products))
    client = mcp_client
    settings = client.put(SETTINGS, headers=admin_token, json={"ask_ai_provider": "codex", "acp_owner_only": False})
    assert settings.status_code == 200, settings.text
    try:
        restart = client.post(api_routes.admin_mcp_ask_ai_restart, headers=admin_token)
        assert restart.json()["acp_status"] == "running"
        with ThreadPoolExecutor(max_workers=1) as pool:
            send = pool.submit(client.post, CHAT, headers=user_token, json={"message": "Look up a barcode"})
            deadline = monotonic() + 10
            while monotonic() < deadline and not send.done():
                permission = client.get(CHAT, headers=user_token).json()["permission"]
                if permission:
                    assert permission["title"] == "Open Food Facts product lookup"
                    url = api_routes.ai_chat_permissions_permission_id(permission["id"])
                    assert client.post(url, headers=user_token, json={"allow": True}).status_code == 204
                    break
                sleep(0.05)
            response = send.result(timeout=10)
        assert response.status_code == 200, response.text
        assert response.json()["reply"] == "Fixture Oats"
    finally:
        client.delete(CHAT, headers=user_token)
        client.put(SETTINGS, headers=admin_token, json={"ask_ai_provider": "api"})
