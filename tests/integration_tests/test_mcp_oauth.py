"""End-to-end checks for the MCP feature in the normal Mealie ASGI app."""

import base64
import hashlib
import json
import os
import subprocess
import sys
from contextlib import nullcontext
from datetime import UTC, datetime, timedelta
from io import BytesIO
from urllib.parse import parse_qs, urlsplit
from uuid import UUID, uuid4

from bs4 import BeautifulSoup
from fastapi import HTTPException
from fastapi.testclient import TestClient
from PIL import Image
from pytest import MonkeyPatch, mark, raises
from sqlalchemy import event
from sqlalchemy.orm import ORMExecuteState

from mealie.db.db_setup import session_context
from mealie.db.models.server.mcp import McpGrant, McpToken
from mealie.db.models.users.users import User
from mealie.mcp import server as mcp_server
from mealie.mcp.consent import McpConnectionUpdate, update_mcp_connection
from mealie.mcp.oauth import REFRESH_REUSE_GRACE, digest, utcnow
from mealie.mcp.tools import TOOL_SCOPES
from mealie.schema.user import PrivateUser

RESOURCE = "http://localhost:8080/mcp"


def _tool(client: TestClient, token: str, name: str, arguments: dict | None = None):
    return client.post(
        "/mcp",
        headers={
            "Authorization": f"Bearer {token}",
            "MCP-Protocol-Version": "2026-07-28",
            "Mcp-Method": "tools/call",
            "Mcp-Name": name,
        },
        json={
            "jsonrpc": "2.0",
            "id": 1,
            "method": "tools/call",
            "params": {
                "name": name,
                "arguments": arguments or {},
                "_meta": {
                    "io.modelcontextprotocol/protocolVersion": "2026-07-28",
                    "io.modelcontextprotocol/clientCapabilities": {},
                    "io.modelcontextprotocol/clientInfo": {"name": "Mealie test", "version": "1"},
                },
            },
        },
    )


def _list_tools(client: TestClient, token: str):
    return client.post(
        "/mcp",
        headers={"Authorization": f"Bearer {token}", "MCP-Protocol-Version": "2026-07-28", "Mcp-Method": "tools/list"},
        json={
            "jsonrpc": "2.0",
            "id": 2,
            "method": "tools/list",
            "params": {
                "_meta": {
                    "io.modelcontextprotocol/protocolVersion": "2026-07-28",
                    "io.modelcontextprotocol/clientCapabilities": {},
                    "io.modelcontextprotocol/clientInfo": {"name": "Mealie test", "version": "1"},
                }
            },
        },
    )


def _consent_form(page: str) -> dict:
    """The consent form as a browser would submit it with the default ticks."""
    soup = BeautifulSoup(page, "html.parser")
    form: dict = {item["name"]: item["value"] for item in soup.select("input[type=hidden]")}
    form["scope"] = [item["value"] for item in soup.select("input[name=scope][checked]")]
    return form


def _png() -> bytes:
    buffer = BytesIO()
    Image.new("RGB", (32, 24), (200, 80, 40)).save(buffer, format="PNG")
    return buffer.getvalue()


def _tool_result(response) -> dict:
    assert response.status_code == 200, response.text
    result = response.json()["result"]
    assert not result["isError"], response.text
    return json.loads(result["content"][0]["text"])


def _assert_inventory_tools(
    client: TestClient, limited_access: str, write_access: str, mealie_auth: dict[str, str], food_id: str
) -> None:
    assert _tool(client, limited_access, "list_freezer_items").status_code == 403
    assert (
        _tool(client, limited_access, "set_pantry_stock_status", {"food_id": food_id, "status": "low"}).status_code
        == 403
    )

    def call(name: str, **arguments: object) -> dict:
        return _tool_result(_tool(client, write_access, name, arguments))

    for status in ("in_stock", "low", "out"):
        assert call("set_pantry_stock_status", food_id=food_id, status=status)["status"] == status
        statuses = client.get("/api/households/pantry/statuses", headers=mealie_auth).json()["statuses"]
        assert statuses.get(food_id, "out") == status
        items = call("list_pantry_items", search="MCP flour")["items"]
        assert items == ([] if status == "out" else [{"foodId": food_id, "name": "MCP flour", "status": status}])

    batch = [{"food_id": food_id, "status": "low"}]
    assert _tool(client, limited_access, "set_pantry_stock_statuses", {"items": batch}).status_code == 403
    assert call("set_pantry_stock_statuses", items=batch) == {
        "updated": [{"foodId": food_id, "name": "MCP flour", "status": "low"}]
    }
    for invalid in (
        [{"food_id": food_id, "status": "in_stock"}, {"food_id": str(uuid4()), "status": "in_stock"}],
        [{"food_id": food_id, "status": "out"}, {"food_id": food_id, "status": "in_stock"}],
    ):
        assert _tool(client, write_access, "set_pantry_stock_statuses", {"items": invalid}).json()["result"]["isError"]
    assert call("list_pantry_items", search="MCP flour")["items"][0]["status"] == "low"
    assert (
        call("set_pantry_stock_statuses", items=[{"food_id": food_id, "status": "out"}])["updated"][0]["status"]
        == "out"
    )
    assert call("list_pantry_items", search="MCP flour")["items"] == []

    package = {"name": "MCP packet", "location": "Main chest", "food_id": food_id}
    added = call("add_freezer_item", item=package)
    item_id = added["id"]
    assert call("list_freezer_items", location="main chest")["items"][0]["id"] == item_id
    updated = call("update_freezer_item", item_id=item_id, item={**package, "location": "Secondary chest"})
    assert updated["location"] == "Secondary chest"
    planned = call("schedule_freezer_item", item_id=item_id, plan={"cook_date": "2026-12-12", "thaw_days": 2})
    assert planned.get("pullDate", planned.get("pull_date")) == "2026-12-10"
    cleared = call("schedule_freezer_item", item_id=item_id, plan={})
    assert cleared.get("pullDate", cleared.get("pull_date")) is None
    call("take_out_freezer_item", item_id=item_id)
    assert call("list_freezer_items", search="MCP packet")["items"] == []

    packs = [{"name": f"MCP bulk pack {index}", "location": "Main chest", "food_id": food_id} for index in range(2)]
    assert _tool(client, limited_access, "add_freezer_items", {"items": packs}).status_code == 403
    bad_food = [*packs, {"name": "MCP bulk pack bad", "location": "Main chest", "food_id": str(uuid4())}]
    assert _tool(client, write_access, "add_freezer_items", {"items": bad_food}).json()["result"]["isError"]
    assert call("list_freezer_items", search="MCP bulk pack")["items"] == []
    ids = [item["id"] for item in call("add_freezer_items", items=packs)["created"]]
    moved = [
        {"item_id": item_id, "item": {**pack, "location": "Garage"}} for item_id, pack in zip(ids, packs, strict=True)
    ]
    assert {item["location"] for item in call("update_freezer_items", items=moved)["updated"]} == {"Garage"}
    plans = [{"item_id": item_id, "plan": {"cook_date": "2026-12-20", "thaw_days": 1}} for item_id in ids]
    scheduled = call("schedule_freezer_items", items=plans)["updated"]
    assert {item.get("pullDate", item.get("pull_date")) for item in scheduled} == {"2026-12-19"}
    unknown = [ids[0], str(uuid4())]
    assert _tool(client, write_access, "take_out_freezer_items", {"item_ids": unknown}).json()["result"]["isError"]
    assert len(call("list_freezer_items", search="MCP bulk pack")["items"]) == 2
    assert len(call("take_out_freezer_items", item_ids=ids)["removed"]) == 2
    assert call("list_freezer_items", search="MCP bulk pack")["items"] == []


def _assert_single_item_tools(
    client: TestClient, read_access: str, write_access: str, mealie_auth: dict[str, str], list_id: str
) -> None:
    day = datetime.now(UTC).date() + timedelta(days=45)
    meal_args = {"date": day.isoformat(), "title": "MCP single meal"}
    shopping_args = {"list_id": list_id, "note": "MCP single item", "quantity": 2}

    for tool, arguments, scope in (
        ("add_meal_plan_entry", meal_args, "mealplans:write"),
        ("add_shopping_item", shopping_args, "shopping:write"),
    ):
        denied = _tool(client, read_access, tool, arguments)
        assert denied.status_code == 403
        assert scope in denied.headers["www-authenticate"]

    def call(tool: str, **arguments: object) -> dict:
        return _tool_result(_tool(client, write_access, tool, arguments))

    breakfast = call("add_meal_plan_entry", date=day.isoformat(), title="MCP breakfast", entry_type="breakfast")
    meal = call("add_meal_plan_entry", **meal_args)
    assert meal["position"] == breakfast["position"] + 1
    assert meal["title"] == meal_args["title"]
    assert meal["entryType"] == "dinner"
    assert "householdId" in meal
    next_day = (day + timedelta(days=1)).isoformat()
    changed = call("update_meal_plan_entry", entry_id=meal["id"], date=next_day, entry_type="lunch")
    assert changed["id"] == meal["id"]
    assert changed["date"] == next_day and changed["entryType"] == "lunch"
    assert client.delete(f"/api/households/mealplans/{meal['id']}", headers=mealie_auth).status_code == 200
    assert client.delete(f"/api/households/mealplans/{breakfast['id']}", headers=mealie_auth).status_code == 200

    added = call("add_shopping_item", **shopping_args)["createdItems"][0]
    assert added["note"] == shopping_args["note"] and added["quantity"] == 2
    item_id = added["id"]
    merged = call("add_shopping_item", **shopping_args)["updatedItems"][0]
    assert merged["id"] == item_id and merged["quantity"] == 4
    updated = call("update_shopping_item", item_id=item_id, quantity=3)["updatedItems"][0]
    assert updated["id"] == item_id and updated["quantity"] == 3
    checked = call("set_shopping_item_checked", item_id=item_id, checked=True)["updatedItems"][0]
    assert checked["id"] == item_id and checked["checked"]
    deleted = call("delete_shopping_item", item_id=item_id)["deletedItems"]
    assert [item["id"] for item in deleted] == [item_id]


def _assert_recipe_content_tools(
    client: TestClient,
    read_access: str,
    write_access: str,
    mealie_auth: dict[str, str],
    food_id: str,
    unit_id: str,
    monkeypatch: MonkeyPatch,
) -> None:
    """Build and edit a whole recipe through MCP calls alone, as a chat client would, and read it back over REST."""

    def call(tool: str, /, **arguments: object) -> dict:
        return _tool_result(_tool(client, write_access, tool, arguments))

    def fails(tool: str, /, **arguments: object) -> bool:
        response = _tool(client, write_access, tool, arguments)
        assert response.status_code == 200, response.text
        return response.json()["result"]["isError"]

    def stored(slug: str) -> dict:
        response = client.get(f"/api/recipes/{slug}", headers=mealie_auth)
        assert response.status_code == 200, response.text
        return response.json()

    def tag_names() -> set[str]:
        return {
            tag["name"]
            for tag in client.get("/api/organizers/tags", params={"perPage": -1}, headers=mealie_auth).json()["items"]
        }

    assert _tool(client, read_access, "create_recipe", {"name": "MCP denied"}).status_code == 403

    created = call(
        "create_recipe",
        name="MCP full pancakes",
        description="Fluffy pancakes.",
        recipe_servings=4,
        recipe_yield_quantity=12,
        recipe_yield="pancakes",
        total_time_minutes=30,
        prep_time_minutes=10,
        perform_time_minutes=20,
        org_url="https://example.com/pancakes",
        tags=["MCP breakfast", "MCP quick"],
        categories=["MCP brunch"],
        tools=["MCP griddle"],
        ingredients=[
            {"title": "Batter", "quantity": 2, "unit": "mcpc", "food": "MCP plain flour", "note": "sifted"},
            {"quantity": 1.5, "unit": "MCP tablespoon", "food": "MCP sugar"},
            {"note": "a pinch of salt"},
        ],
        instructions=[
            {"text": "Whisk the dry ingredients.", "ingredient_numbers": [1, 2, 3]},
            {"title": "Cook", "text": "Cook on the griddle.", "duration_seconds": 120},
        ],
        notes=[{"title": "Tip", "text": "Rest the batter."}],
        nutrition={"calories": "250"},
        settings={"show_nutrition": True},
    )
    slug = created["slug"]
    recipe = stored(slug)
    assert recipe["name"] == "MCP full pancakes" and recipe["description"] == "Fluffy pancakes."
    assert recipe["recipeServings"] == 4 and recipe["recipeYieldQuantity"] == 12 and recipe["recipeYield"] == "pancakes"
    assert (recipe["totalTimeSeconds"], recipe["prepTimeSeconds"], recipe["performTimeSeconds"]) == (1800, 600, 1200)
    assert recipe["orgURL"] == "https://example.com/pancakes"
    assert {tag["name"] for tag in recipe["tags"]} == {"MCP breakfast", "MCP quick"}
    assert [category["name"] for category in recipe["recipeCategory"]] == ["MCP brunch"]
    assert [tool["name"] for tool in recipe["tools"]] == ["MCP griddle"]
    flour, sugar, salt = recipe["recipeIngredient"]
    # Existing foods and units are matched by alias or abbreviation, so they are not created again.
    assert flour["food"]["id"] == food_id and flour["unit"]["id"] == unit_id
    assert flour["quantity"] == 2 and flour["note"] == "sifted" and flour["title"] == "Batter"
    assert sugar["food"]["name"] == "MCP sugar" and sugar["unit"]["name"] == "MCP tablespoon"
    assert salt["food"] is None and salt["note"] == "a pinch of salt"
    first, second = recipe["recipeInstructions"]
    assert first["text"] == "Whisk the dry ingredients."
    assert [ref["referenceId"] for ref in first["ingredientReferences"]] == [
        flour["referenceId"],
        sugar["referenceId"],
        salt["referenceId"],
    ]
    assert second["title"] == "Cook" and second["durationSeconds"] == 120
    assert [(note["title"], note["text"]) for note in recipe["notes"]] == [("Tip", "Rest the batter.")]
    assert recipe["nutrition"]["calories"] == "250" and recipe["settings"]["showNutrition"] is True
    assert created["ingredients"][0]["food"] == "MCP flour"

    # The ingredient list and steps are replaced as a whole: kept rows and steps keep their ids and links.
    updated = call(
        "update_recipe",
        slug_or_id=slug,
        name="MCP buttermilk pancakes",
        prep_time_minutes=0,
        tags=["MCP breakfast", "MCP weekend"],
        ingredients=[
            {"reference_id": salt["referenceId"]},
            {"reference_id": flour["referenceId"], "quantity": 3},
            {"quantity": 1, "unit": "mcpc", "food": "MCP buttermilk"},
        ],
        instructions=[
            {"id": second["id"], "text": "Cook until golden."},
            {"id": first["id"]},
            {
                "text": "Stir in the buttermilk.",
                "ingredient_numbers": [3],
                "ingredient_reference_ids": [flour["referenceId"]],
            },
        ],
    )
    new_slug = updated["slug"]
    recipe = stored(new_slug)
    assert recipe["name"] == "MCP buttermilk pancakes" and recipe["prepTimeSeconds"] is None
    assert recipe["totalTimeSeconds"] == 1800 and recipe["description"] == "Fluffy pancakes."
    assert {tag["name"] for tag in recipe["tags"]} == {"MCP breakfast", "MCP weekend"}
    rows = recipe["recipeIngredient"]
    assert [row["referenceId"] for row in rows[:2]] == [salt["referenceId"], flour["referenceId"]]
    assert rows[1]["quantity"] == 3 and rows[1]["note"] == "sifted" and rows[1]["food"]["id"] == food_id
    assert rows[2]["food"]["name"] == "MCP buttermilk" and len(rows) == 3
    steps = recipe["recipeInstructions"]
    # Mealie gives steps new ids on every save, so match them by content.
    assert [step["text"] for step in steps] == [
        "Cook until golden.",
        "Whisk the dry ingredients.",
        "Stir in the buttermilk.",
    ]
    assert steps[0]["title"] == "Cook" and steps[0]["durationSeconds"] == 120
    assert [step["id"] for step in updated["instructions"]] == [step["id"] for step in steps]
    # The kept step keeps its links, less the sugar row that was removed.
    assert [ref["referenceId"] for ref in steps[1]["ingredientReferences"]] == [
        flour["referenceId"],
        salt["referenceId"],
    ]
    assert [ref["referenceId"] for ref in steps[2]["ingredientReferences"]] == [
        flour["referenceId"],
        rows[2]["referenceId"],
    ]
    assert [note["text"] for note in recipe["notes"]] == ["Rest the batter."]

    # A call that is not valid changes nothing, not even the tags it names.
    for bad in (
        {"tags": ["MCP never made"], "ingredients": [{"reference_id": str(uuid4())}]},
        {"tags": ["MCP never made"], "instructions": [{"id": str(uuid4())}]},
        {"tags": ["MCP never made"], "instructions": [{"text": "Mix.", "ingredient_numbers": [9]}]},
        {"tags": ["MCP never made"], "ingredients": [{"quantity": 1}]},
        {"tags": ["MCP never made"], "ingredients": [{"food": "x", "food_id": food_id}]},
        {"tags": ["MCP never made"], "instructions": [{"title": "No text"}]},
    ):
        assert fails("update_recipe", slug_or_id=new_slug, **bad), bad
    assert "MCP never made" not in tag_names()
    assert stored(new_slug)["recipeIngredient"] == rows
    assert fails("update_recipe", slug_or_id=new_slug)

    # Batch create checks every recipe first and creates none when one is not valid.
    assert fails(
        "create_recipes",
        recipes=[{"name": "MCP batch good"}, {"name": "MCP batch bad", "instructions": [{"id": str(uuid4())}]}],
    )
    assert client.get("/api/recipes", params={"search": "MCP batch"}, headers=mealie_auth).json()["items"] == []
    batch = call(
        "create_recipes",
        names=["MCP batch named"],
        recipes=[{"name": "MCP batch full", "ingredients": [{"note": "1 egg"}], "instructions": [{"text": "Boil."}]}],
    )["created"]
    assert [item["name"] for item in batch] == ["MCP batch named", "MCP batch full"]
    assert stored(batch[1]["slug"])["recipeInstructions"][0]["text"] == "Boil."
    updated_batch = call(
        "update_recipes",
        recipes=[
            {"slug_or_id": batch[0]["slug"], "recipe_servings": 2, "ingredients": [{"note": "2 eggs"}]},
            {"slug_or_id": batch[1]["slug"], "categories": ["MCP brunch"]},
        ],
    )["updated"]
    assert [row["note"] for row in updated_batch[0]["ingredients"]] == ["2 eggs"]
    assert updated_batch[1]["categories"] == ["MCP brunch"]

    parsed = call("parse_ingredients", lines=["2 cups flour", "1 tsp salt"])["ingredients"]
    assert [row["input"] for row in parsed] == ["2 cups flour", "1 tsp salt"]
    assert parsed[0]["quantity"] == 2
    assert [item["name"] for item in call("list_recipe_organizers", kind="tags", search="MCP week")["items"]] == [
        "MCP weekend"
    ]
    assert call("list_recipe_organizers", kind="tools")["items"][0]["name"] == "MCP griddle"

    copy = call("duplicate_recipe", slug_or_id=new_slug, name="MCP pancake copy")
    copied = stored(copy["slug"])
    assert copied["name"] == "MCP pancake copy" and len(copied["recipeIngredient"]) == 3
    made = call("set_recipe_last_made", slug_or_id=copy["id"])
    assert made["lastMade"]
    assert call("set_recipes_want_to_try", slugs_or_ids=[copy["slug"]])["updated"][0]["wantToTry"] is True
    assert [item["slug"] for item in call("list_want_to_try")["items"]] == [copy["slug"]]
    rated = call("set_recipe_rating", slug_or_id=copy["slug"], rating=4, is_favorite=True)
    assert rated == {"slug": copy["slug"], "rating": 4, "isFavorite": True}
    own = client.get(f"/api/users/self/ratings/{copy['id']}", headers=mealie_auth).json()
    assert own["rating"] == 4 and own["isFavorite"] is True

    from mealie.schema.recipe.recipe import RecipeDraft

    async def scraped(url, repos, translator, html=None, **kwargs):
        assert url == "https://example.com/soup"
        return RecipeDraft(
            name="MCP imported soup", recipe_ingredient=["1 onion"], recipe_instructions=[{"text": "Simmer."}]
        ), None

    monkeypatch.setattr("mealie.mcp.tools.create_from_html", scraped)
    imported = call("import_recipe_from_url", url="https://example.com/soup")
    soup = stored(imported["slug"])
    assert soup["name"] == "MCP imported soup" and soup["recipeInstructions"][0]["text"] == "Simmer."

    day = (datetime.now(UTC).date() + timedelta(days=60)).isoformat()
    meal = call("add_meal_plan_entry", date=day, recipe_id=copy["id"])
    cooked = call("set_meal_plan_entry_cooked", entry_id=meal["id"], note="Great with syrup.")
    assert cooked["cooked"] is True
    assert client.get(f"/api/households/mealplans/{meal['id']}", headers=mealie_auth).json()["cooked"] is True
    assert fails("delete_meal_plan_entries", entry_ids=[meal["id"], 987654321])
    assert call("delete_meal_plan_entries", entry_ids=[meal["id"]])["deleted"][0]["id"] == meal["id"]
    assert client.get(f"/api/households/mealplans/{meal['id']}", headers=mealie_auth).status_code == 404

    shopping = call("create_shopping_list", name="MCP pancake shop")
    changes = call(
        "add_recipes_to_shopping_list", list_id=shopping["id"], recipes=[{"recipe_id": copy["id"], "scale": 2}]
    )
    assert len(changes["created"]) == 3
    stored_list = client.get(f"/api/households/shopping/lists/{shopping['id']}", headers=mealie_auth).json()
    assert len(stored_list["listItems"]) == 3
    assert call("delete_shopping_list", list_id=shopping["id"])["deleted"]["id"] == shopping["id"]
    assert client.get(f"/api/households/shopping/lists/{shopping['id']}", headers=mealie_auth).status_code == 404

    deleted = call("delete_recipes", slugs_or_ids=[copy["slug"], imported["id"]])["deleted"]
    assert {item["slug"] for item in deleted} == {copy["slug"], imported["slug"]}
    assert client.get(f"/api/recipes/{copy['slug']}", headers=mealie_auth).status_code == 404
    assert fails("delete_recipes", slugs_or_ids=[new_slug, "mcp-no-such-recipe"])
    assert client.get(f"/api/recipes/{new_slug}", headers=mealie_auth).status_code == 200


def test_native_mcp_oauth_flow_and_switch(mcp_client: TestClient, monkeypatch: MonkeyPatch) -> None:
    # This test sends several OAuth flows and tool batches from one client address.
    monkeypatch.setitem(mcp_server._rate_limits, "/mcp", (180, 60))
    with nullcontext(mcp_client) as client:
        login = client.post("/api/auth/token", data={"username": "changeme@example.com", "password": "MyPassword"})
        assert login.status_code == 200
        mealie_auth = {"Authorization": f"Bearer {login.json()['access_token']}"}
        assert client.put("/api/admin/mcp", json={"enabled": False}).status_code == 200
        assert client.get("/mcp").status_code == 404
        assert client.get("/.well-known/oauth-protected-resource/mcp").status_code == 404
        assert client.put("/api/admin/mcp", json={"enabled": True}).status_code == 200

        metadata = client.get("/.well-known/oauth-protected-resource/mcp").json()
        assert metadata["resource"] == RESOURCE
        assert "recipes:read" in metadata["scopes_supported"]
        auth_metadata = client.get("/.well-known/oauth-authorization-server/oauth").json()
        assert auth_metadata["issuer"] == "http://localhost:8080/oauth"
        assert "none" in auth_metadata["token_endpoint_auth_methods_supported"]
        assert auth_metadata["code_challenge_methods_supported"] == ["S256"]
        preflight = client.options(
            "/.well-known/oauth-protected-resource/mcp",
            headers={
                "Origin": "http://localhost:6274",
                "Access-Control-Request-Method": "GET",
                "Access-Control-Request-Headers": "mcp-protocol-version",
            },
        )
        assert preflight.status_code == 200
        assert preflight.headers["access-control-allow-origin"] in ("*", "http://localhost:6274")
        for probe in ("/.well-known/openid-configuration", "/.well-known/oauth-protected-resource"):
            missing = client.get(probe)
            assert missing.status_code == 404 and missing.headers["content-type"].startswith("application/json")
        assert client.get("/mcp").status_code == 401
        assert _tool(client, login.json()["access_token"], "get_profile").status_code == 401
        registration = client.post(
            "/oauth/register",
            json={
                "client_name": "Mealie test client",
                "redirect_uris": ["http://127.0.0.1:5599/callback"],
                "token_endpoint_auth_method": "none",
                "application_type": "native",
            },
        )
        assert registration.status_code in (200, 201), registration.text
        client_id = registration.json()["client_id"]
        extra_scopes = client.post(
            "/oauth/register",
            json={
                "client_name": "Client asking for OIDC scopes",
                "redirect_uris": ["http://127.0.0.1:5599/callback"],
                "token_endpoint_auth_method": "none",
                "application_type": "native",
                "scope": "openid offline_access recipes:read",
            },
        )
        assert extra_scopes.status_code in (200, 201), extra_scopes.text

        verifier = "test-verifier-for-mcp-oauth-pkce-12345678901234567890"
        challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).rstrip(b"=").decode()
        auth_params = {
            "client_id": client_id,
            "redirect_uri": "http://127.0.0.1:5599/callback",
            "response_type": "code",
            "code_challenge": challenge,
            "code_challenge_method": "S256",
            "resource": RESOURCE,
            "scope": "profile:read recipes:read",
            "state": "test-state",
        }
        default_authorization = client.get(
            "/oauth/authorize",
            params={key: value for key, value in auth_params.items() if key != "scope"},
            follow_redirects=False,
        )
        assert default_authorization.status_code == 302, default_authorization.text
        default_consent = client.get(default_authorization.headers["location"])
        assert default_consent.status_code == 200
        csp = default_consent.headers["content-security-policy"]
        assert "form-action 'self' http://127.0.0.1:5599" in csp
        assert "you will be sent to <strong>127.0.0.1:5599</strong>" in default_consent.text
        assert "registered itself and is not verified" in default_consent.text
        # Read permissions start selected. Write permissions are available for opt-in.
        default_form = _consent_form(default_consent.text)
        default_scopes = ["recipes:read", "mealplans:read", "shopping:read", "freezer:read", "pantry:read"]
        write_scopes = ["recipes:write", "mealplans:write", "shopping:write", "freezer:write", "pantry:write"]
        assert default_form["scope"] == default_scopes
        assert [
            item["value"]
            for item in BeautifulSoup(default_consent.text, "html.parser").select("input[name=scope]:not([checked])")
        ] == write_scopes
        assert "Create and change your household shopping lists" in default_consent.text
        default_denial = client.post(
            "/oauth/consent", data={**default_form, "decision": "deny"}, follow_redirects=False
        )
        assert default_denial.status_code == 302
        assert parse_qs(urlsplit(default_denial.headers["location"]).query)["error"] == ["access_denied"]
        wrong_redirect = client.get(
            "/oauth/authorize",
            params={**auth_params, "redirect_uri": "http://127.0.0.1:5599/other"},
            follow_redirects=False,
        )
        assert wrong_redirect.status_code == 400
        # RFC 8252 section 7.3: native apps pick their loopback port at runtime
        other_port = client.get(
            "/oauth/authorize",
            params={**auth_params, "redirect_uri": "http://127.0.0.1:5600/callback"},
            follow_redirects=False,
        )
        assert other_port.status_code == 302
        assert urlsplit(other_port.headers["location"]).path == "/oauth/consent"
        # Clients differ in how they send the resource indicator and which scopes they ask for
        for variant in (
            {"resource": None},
            {"resource": RESOURCE + "/"},
            {"resource": RESOURCE.removesuffix("/mcp")},
            {"scope": "openid profile:read recipes:read offline_access"},
        ):
            variant_params = {key: value for key, value in {**auth_params, **variant}.items() if value is not None}
            response = client.get("/oauth/authorize", params=variant_params, follow_redirects=False)
            assert urlsplit(response.headers["location"]).path == "/oauth/consent", variant
        wrong_resource = client.get(
            "/oauth/authorize", params={**auth_params, "resource": "https://wrong.example/mcp"}, follow_redirects=False
        )
        assert parse_qs(urlsplit(wrong_resource.headers["location"]).query)["error"] == ["invalid_target"]
        plain_pkce = client.get(
            "/oauth/authorize", params={**auth_params, "code_challenge_method": "plain"}, follow_redirects=False
        )
        assert plain_pkce.status_code == 302
        assert "error" in parse_qs(urlsplit(plain_pkce.headers["location"]).query)
        authorization = client.get("/oauth/authorize", params=auth_params, follow_redirects=False)
        assert authorization.status_code == 302, authorization.text
        consent = client.get(authorization.headers["location"])
        assert consent.status_code == 200
        assert "Read recipes" in consent.text
        # The user unticks everything except reading recipes
        form = {**_consent_form(consent.text), "scope": ["recipes:read"]}
        for csrf in ("", "é", "wrong"):
            invalid_form = {**form, "csrf": csrf, "decision": "approve"}
            assert client.post("/oauth/consent", data=invalid_form).status_code == 403
        missing_csrf = {key: value for key, value in form.items() if key != "csrf"}
        assert client.post("/oauth/consent", data={**missing_csrf, "decision": "approve"}).status_code == 403
        session_cookie = f"mealie.access_token={client.cookies['mealie.access_token']}".encode()
        for csrf_cookie, csrf in (
            (b"", form["csrf"]),
            (b"; mealie.mcp.csrf=", ""),
            (b"; mealie.mcp.csrf=\xe9", form["csrf"]),
        ):
            invalid_form = {**form, "csrf": csrf, "decision": "approve"}
            assert (
                client.post(
                    "/oauth/consent", data=invalid_form, headers=[(b"cookie", session_cookie + csrf_cookie)]
                ).status_code
                == 403
            )
        approval = client.post("/oauth/consent", data={**form, "decision": "approve"}, follow_redirects=False)
        assert approval.status_code == 302, approval.text
        code = parse_qs(urlsplit(approval.headers["location"]).query)["code"][0]
        token_fields = {
            "grant_type": "authorization_code",
            "code": code,
            "code_verifier": verifier,
            "client_id": client_id,
            "redirect_uri": auth_params["redirect_uri"],
            "resource": RESOURCE,
        }
        assert (
            client.post("/oauth/token", data={**token_fields, "resource": "https://wrong.example/mcp"}).status_code
            == 400
        )
        assert client.post("/oauth/token", data={**token_fields, "code_verifier": "wrong"}).status_code == 400
        # The resource indicator is optional at the token endpoint
        tokens = client.post("/oauth/token", data={k: v for k, v in token_fields.items() if k != "resource"})
        assert tokens.status_code == 200, tokens.text
        access = tokens.json()["access_token"]
        assert client.post("/oauth/token", data=token_fields).status_code == 400  # one-time code
        listed = _list_tools(client, access)
        assert listed.status_code == 200, listed.text
        advertised = {tool["name"]: tool for tool in listed.json()["result"]["tools"]}
        assert advertised.keys() == TOOL_SCOPES.keys()
        for name, required_scope in TOOL_SCOPES.items():
            assert advertised[name]["securitySchemes"] == [{"type": "oauth2", "scopes": [required_scope]}]
            assert advertised[name]["_meta"]["securitySchemes"] == advertised[name]["securitySchemes"]
        assert advertised["get_profile"]["_meta"]["openai/profile"] is True
        assert advertised["get_profile"]["outputSchema"]["additionalProperties"] is False
        profile_response = _tool(client, access, "get_profile")
        profile = _tool_result(profile_response)
        assert profile_response.json()["result"]["structuredContent"]["id"] == profile["id"]
        _tool_result(_tool(client, access, "search_recipes"))
        denied = _tool(
            client,
            access,
            "add_shopping_items",
            {"list_id": "00000000-0000-0000-0000-000000000000", "items": [{"note": "Milk"}]},
        )
        assert denied.status_code == 403
        # Step-up keeps the scopes already granted so re-authorizing doesn't drop read access
        assert 'scope="profile:read recipes:read shopping:write"' in denied.headers["www-authenticate"]
        assert denied.json()["result"]["_meta"]["mcp/www_authenticate"] == [denied.headers["www-authenticate"]]
        assert client.get("/api/users/self", headers={"Authorization": f"Bearer {access}"}).status_code == 401
        read_connection = client.get("/api/users/mcp/connections", headers=mealie_auth).json()[0]
        read_grant_id = read_connection["id"]
        assert read_connection["scopes"] == ["profile:read", "recipes:read"]

        # Connection edits can only remove existing scopes.
        connection_url = f"/api/users/mcp/connections/{read_grant_id}"
        assert client.put(connection_url, json={"scopes": ["admin"]}, headers=mealie_auth).status_code == 400
        widened = client.put(connection_url, json={"scopes": ["recipes:read", "shopping:read"]}, headers=mealie_auth)
        assert widened.status_code == 400, widened.text
        assert client.get("/api/users/mcp/connections", headers=mealie_auth).json()[0] == read_connection
        assert _tool(client, access, "list_shopping_lists").status_code == 403

        read_refresh_fields = {
            "grant_type": "refresh_token",
            "refresh_token": tokens.json()["refresh_token"],
            "client_id": client_id,
            "resource": RESOURCE,
        }
        expanded = client.post("/oauth/token", data={**read_refresh_fields, "scope": "shopping:read"})
        assert expanded.status_code == 400 and expanded.json()["error"] == "invalid_scope"

        downscoped = client.post("/oauth/token", data={**read_refresh_fields, "scope": "profile:read"})
        assert downscoped.status_code == 200, downscoped.text
        assert downscoped.json()["scope"] == "profile:read"
        downscoped_access = downscoped.json()["access_token"]
        _tool_result(_tool(client, downscoped_access, "get_profile"))
        assert _tool(client, downscoped_access, "search_recipes").status_code == 403
        assert _tool(client, downscoped_access, "list_shopping_lists").status_code == 403

        replacement_fields = {**read_refresh_fields, "refresh_token": downscoped.json()["refresh_token"]}
        expanded = client.post("/oauth/token", data={**replacement_fields, "scope": "shopping:read"})
        assert expanded.status_code == 400 and expanded.json()["error"] == "invalid_scope"
        renewed = client.post("/oauth/token", data=replacement_fields)
        assert renewed.status_code == 200, renewed.text
        assert renewed.json()["scope"] == "profile:read recipes:read"
        renewed_access = renewed.json()["access_token"]
        _tool_result(_tool(client, renewed_access, "search_recipes"))
        assert _tool(client, renewed_access, "list_shopping_lists").status_code == 403

        # Removing a granted scope affects existing tokens and refreshes immediately.
        narrowed = client.put(connection_url, json={"scopes": []}, headers=mealie_auth)
        assert narrowed.json()["scopes"] == ["profile:read"]
        assert _tool(client, access, "search_recipes").status_code == 403
        assert _tool(client, renewed_access, "search_recipes").status_code == 403
        restricted_fields = {**read_refresh_fields, "refresh_token": renewed.json()["refresh_token"]}
        restricted = client.post("/oauth/token", data={**restricted_fields, "scope": "recipes:read"})
        assert restricted.status_code == 400 and restricted.json()["error"] == "invalid_scope"
        restricted = client.post("/oauth/token", data=restricted_fields)
        assert restricted.status_code == 200, restricted.text
        assert restricted.json()["scope"] == "profile:read"
        _tool_result(_tool(client, access, "get_profile"))
        assert client.put(connection_url, json={"scopes": ["recipes:read"]}, headers=mealie_auth).status_code == 400
        assert _tool(client, access, "search_recipes").status_code == 403

        # A separate approval can add selected write scopes without changing the first grant.
        write_auth = client.get(
            "/oauth/authorize",
            params={
                **auth_params,
                "scope": " ".join(
                    [
                        "profile:read",
                        "recipes:read",
                        "recipes:write",
                        "mealplans:read",
                        "mealplans:write",
                        "shopping:read",
                        "shopping:write",
                        "freezer:read",
                        "freezer:write",
                        "pantry:read",
                        "pantry:write",
                    ]
                ),
            },
            follow_redirects=False,
        )
        write_consent = client.get(write_auth.headers["location"])
        write_form = _consent_form(write_consent.text)
        assert write_form["scope"] == default_scopes
        write_form["scope"] = default_scopes + write_scopes
        write_approval = client.post(
            "/oauth/consent", data={**write_form, "decision": "approve"}, follow_redirects=False
        )
        write_code = parse_qs(urlsplit(write_approval.headers["location"]).query)["code"][0]
        write_token = client.post("/oauth/token", data={**token_fields, "code": write_code})
        assert write_token.status_code == 200
        write_access = write_token.json()["access_token"]
        shopping_list = client.post(
            "/api/households/shopping/lists", json={"name": "MCP test list"}, headers=mealie_auth
        )
        assert shopping_list.status_code == 201, shopping_list.text
        list_id = shopping_list.json()["id"]
        _assert_single_item_tools(client, access, write_access, mealie_auth, list_id)
        item = _tool_result(
            _tool(client, write_access, "add_shopping_items", {"list_id": list_id, "items": [{"note": "Milk"}]})
        )
        item_id = item["created"][0]["id"]
        _tool_result(
            _tool(client, write_access, "update_shopping_items", {"items": [{"item_id": item_id, "quantity": 2}]})
        )
        _tool_result(
            _tool(client, write_access, "update_shopping_items", {"items": [{"item_id": item_id, "checked": True}]})
        )
        _tool_result(_tool(client, write_access, "get_shopping_list", {"list_id": list_id}))
        _tool_result(_tool(client, write_access, "list_shopping_lists"))

        created_list = _tool_result(_tool(client, write_access, "create_shopping_list", {"name": "MCP groceries"}))
        new_list_id = created_list["id"]
        renamed = _tool_result(
            _tool(client, write_access, "rename_shopping_list", {"list_id": new_list_id, "name": "MCP weekly shop"})
        )
        assert renamed["name"] == "MCP weekly shop"
        food = client.post(
            "/api/foods", json={"name": "MCP flour", "aliases": [{"name": "MCP plain flour"}]}, headers=mealie_auth
        )
        assert food.status_code == 201, food.text
        food_id = food.json()["id"]
        _assert_inventory_tools(client, access, write_access, mealie_auth, food_id)
        unit = client.post(
            "/api/units",
            json={"name": "MCP cup", "abbreviation": "mcpc", "aliases": [{"name": "MCP cups"}]},
            headers=mealie_auth,
        )
        assert unit.status_code == 201, unit.text
        unit_id = unit.json()["id"]
        added = _tool_result(
            _tool(
                client,
                write_access,
                "add_shopping_items",
                {
                    "list_id": new_list_id,
                    "items": [
                        {"note": "Eggs"},
                        {"note": "Bread"},
                        {"note": "Butter"},
                        {"food_id": food_id, "unit_id": unit_id, "quantity": 2},
                    ],
                },
            )
        )
        assert len(added["created"]) == 4
        assert added["created"][3]["foodId"] == food_id and added["created"][3]["unitId"] == unit_id
        # A batch with one item that is not valid adds nothing.
        for bad_items in (
            [{"note": "Jam"}, {"note": "Ham", "food_id": str(uuid4())}],
            [{"note": "Jam"}, {"note": " "}],
            [{"note": "Jam"}, {"note": "Ham", "quantity": 0}],
            [],
        ):
            assert _tool(
                client, write_access, "add_shopping_items", {"list_id": new_list_id, "items": bad_items}
            ).json()["result"]["isError"], bad_items
        items = _tool_result(_tool(client, write_access, "get_shopping_list", {"list_id": new_list_id}))["listItems"]
        assert len(items) == 4
        checked = _tool_result(
            _tool(
                client,
                write_access,
                "update_shopping_items",
                {"items": [{"item_id": item["id"], "checked": True} for item in items[:3]]},
            )
        )
        assert len(checked["updated"]) == 3 and all(item["checked"] for item in checked["updated"])
        # One unknown item stops the whole batch.
        assert _tool(
            client,
            write_access,
            "update_shopping_items",
            {"items": [{"item_id": items[3]["id"], "checked": True}, {"item_id": str(uuid4()), "checked": True}]},
        ).json()["result"]["isError"]
        assert _tool(
            client,
            write_access,
            "update_shopping_items",
            {"items": [{"item_id": items[3]["id"], "checked": True}, {"item_id": items[3]["id"], "checked": False}]},
        ).json()["result"]["isError"]
        items = _tool_result(_tool(client, write_access, "get_shopping_list", {"list_id": new_list_id}))["listItems"]
        assert [item["checked"] for item in items] == [True, True, True, False]
        unlinked = _tool_result(
            _tool(
                client, write_access, "update_shopping_items", {"items": [{"item_id": items[3]["id"], "unit_id": ""}]}
            )
        )
        assert unlinked["updated"][0]["unitId"] is None and unlinked["updated"][0]["foodId"] == food_id
        removed = _tool_result(
            _tool(client, write_access, "delete_shopping_items", {"item_ids": [items[2]["id"], items[3]["id"]]})
        )
        assert sorted(removed["deleted"]) == sorted([items[2]["id"], items[3]["id"]])
        _tool_result(_tool(client, write_access, "set_all_shopping_items_checked", {"list_id": new_list_id}))
        items = _tool_result(_tool(client, write_access, "get_shopping_list", {"list_id": new_list_id}))["listItems"]
        assert len(items) == 2 and all(item["checked"] for item in items)
        _tool_result(
            _tool(
                client,
                write_access,
                "update_shopping_items",
                {"items": [{"item_id": items[0]["id"], "checked": False}]},
            )
        )
        cleared = _tool_result(_tool(client, write_access, "clear_checked_shopping_items", {"list_id": new_list_id}))
        assert [item["id"] for item in cleared["deletedItems"]] == [items[1]["id"]]
        items = _tool_result(_tool(client, write_access, "get_shopping_list", {"list_id": new_list_id}))["listItems"]
        assert [item["id"] for item in items] == [items[0]["id"]]
        assert _tool(client, write_access, "create_shopping_list", {"name": " "}).json()["result"]["isError"]

        recipe = _tool_result(_tool(client, write_access, "create_recipe", {"name": "MCP test recipe"}))
        _tool_result(_tool(client, write_access, "get_recipe", {"slug_or_id": recipe["slug"]}))
        _tool_result(
            _tool(client, write_access, "update_recipe", {"slug_or_id": recipe["slug"], "name": "MCP recipe updated"})
        )
        upload = _tool_result(_tool(client, write_access, "create_recipe_image_upload", {"slug_or_id": recipe["id"]}))
        assert upload["method"] == "PUT" and upload["upload_url"] in upload["command"]
        upload_path = urlsplit(upload["upload_url"]).path
        assert client.put(upload_path, content=b"plain text").status_code == 400
        uploaded = client.put(upload_path, content=_png())
        assert uploaded.status_code == 200, uploaded.text
        stored = client.get(f"/api/recipes/{uploaded.json()['slug']}", headers=mealie_auth).json()
        assert stored["image"] == uploaded.json()["image"]
        media = client.get(f"/api/media/recipes/{stored['id']}/images/original.webp")
        assert media.status_code == 200
        assert Image.open(BytesIO(media.content)).size == (32, 24)
        assert client.put(upload_path, content=_png()).status_code == 409
        assert client.put(upload_path + "x", content=_png()).status_code == 404
        too_large = _tool_result(
            _tool(client, write_access, "create_recipe_image_upload", {"slug_or_id": recipe["id"]})
        )
        too_large_path = urlsplit(too_large["upload_url"]).path
        assert client.put(too_large_path, content=b"x" * (20 * 1024 * 1024 + 1)).status_code == 413
        assert _tool(
            client, write_access, "set_recipe_image_from_url", {"slug_or_id": recipe["id"], "image_url": " "}
        ).json()["result"]["isError"]
        # Bulk recipe tools: all recipes are checked before any changes.
        created = _tool_result(
            _tool(client, write_access, "create_recipes", {"names": ["MCP bulk one", "MCP bulk two"]})
        )
        bulk = created["created"]
        assert [item["name"] for item in bulk] == ["MCP bulk one", "MCP bulk two"]
        assert _tool(client, write_access, "create_recipes", {"names": ["MCP bulk three", " "]}).json()["result"][
            "isError"
        ]
        changes = [
            {"slug_or_id": bulk[0]["slug"], "description": "First"},
            {"slug_or_id": bulk[1]["id"], "nutrition": {"calories": "420"}},
        ]
        updated = _tool_result(_tool(client, write_access, "update_recipes", {"recipes": changes}))["updated"]
        assert updated[1]["nutrition"]["calories"] == "420"
        missing = [{"slug_or_id": bulk[0]["slug"], "name": "Renamed"}, {"slug_or_id": "no-such-recipe", "name": "X"}]
        assert _tool(client, write_access, "update_recipes", {"recipes": missing}).json()["result"]["isError"]
        twice = [{"slug_or_id": bulk[0]["slug"], "name": "A"}, {"slug_or_id": bulk[0]["id"], "name": "B"}]
        assert _tool(client, write_access, "update_recipes", {"recipes": twice}).json()["result"]["isError"]
        assert _tool_result(_tool(client, write_access, "get_recipe", {"slug_or_id": bulk[0]["slug"]}))["name"] == (
            "MCP bulk one"
        )
        uploads = _tool_result(
            _tool(client, write_access, "create_recipe_image_uploads", {"slugs_or_ids": [b["id"] for b in bulk]})
        )["uploads"]
        assert [item["slug"] for item in uploads] == [b["slug"] for b in bulk]
        assert len({item["upload_url"] for item in uploads}) == 2
        no_url = [
            {"slug_or_id": bulk[0]["id"], "image_url": "https://example.com/a.png"},
            {"slug_or_id": bulk[1]["id"], "image_url": " "},
        ]
        assert _tool(client, write_access, "set_recipe_images_from_urls", {"images": no_url}).json()["result"][
            "isError"
        ]
        # Foods and units are found in one call, by name, plural, abbreviation, or alias.
        found_foods = _tool_result(
            _tool(client, write_access, "list_foods", {"search": ["mcp plain flour", "MCP flo", "no such food"]})
        )["results"]
        assert found_foods[0]["matches"][0]["id"] == food_id and found_foods[0]["matches"][0]["exact"]
        assert found_foods[1]["matches"][0]["id"] == food_id and not found_foods[1]["matches"][0]["exact"]
        assert found_foods[2]["matches"] == []
        assert any(
            item["id"] == food_id
            for item in _tool_result(_tool(client, write_access, "list_foods", {"per_page": 100}))["items"]
        )
        found_units = _tool_result(_tool(client, write_access, "list_units", {"search": ["mcpc", "MCP cups"]}))[
            "results"
        ]
        assert all(result["matches"][0]["id"] == unit_id and result["matches"][0]["exact"] for result in found_units)

        _assert_recipe_content_tools(client, access, write_access, mealie_auth, food_id, unit_id, monkeypatch)

        # Ingredient rows change in place and keep their text and their links to steps.
        parsed_slug = client.post("/api/recipes", json={"name": "MCP ingredient recipe"}, headers=mealie_auth).json()
        parsed = client.get(f"/api/recipes/{parsed_slug}", headers=mealie_auth).json()
        flour_ref, salt_ref = str(uuid4()), str(uuid4())
        parsed["recipeIngredient"] = [
            {"referenceId": flour_ref, "note": "2 cups plain flour", "quantity": 0},
            {"referenceId": salt_ref, "note": "a pinch of salt", "originalText": "a pinch of salt", "quantity": 0},
        ]
        parsed["recipeInstructions"] = [
            {
                "id": str(uuid4()),
                "text": "Mix.",
                "ingredientReferences": [{"referenceId": flour_ref}, {"referenceId": salt_ref}],
            }
        ]
        assert client.put(f"/api/recipes/{parsed_slug}", json=parsed, headers=mealie_auth).status_code == 200
        foods_before = client.get("/api/foods", params={"perPage": -1}, headers=mealie_auth).json()["total"]
        rows = _tool_result(
            _tool(
                client,
                write_access,
                "update_recipe_ingredients",
                {
                    "slug_or_id": parsed_slug,
                    "ingredients": [
                        {"reference_id": flour_ref, "quantity": 2, "unit_id": unit_id, "food_id": food_id, "note": ""},
                        {"reference_id": salt_ref, "note": "to taste"},
                    ],
                },
            )
        )["ingredients"]
        assert [row["referenceId"] for row in rows] == [flour_ref, salt_ref]
        stored_recipe = client.get(f"/api/recipes/{parsed_slug}", headers=mealie_auth).json()
        flour, salt = stored_recipe["recipeIngredient"]
        assert flour["food"]["id"] == food_id and flour["unit"]["id"] == unit_id and flour["quantity"] == 2
        assert flour["originalText"] == "2 cups plain flour" and flour["note"] == ""
        assert "MCP flour" in flour["display"]
        assert salt["originalText"] == "a pinch of salt" and salt["note"] == "to taste"
        assert stored_recipe["recipeInstructions"][0]["ingredientReferences"] == [
            {"referenceId": flour_ref},
            {"referenceId": salt_ref},
        ]
        assert client.get("/api/foods", params={"perPage": -1}, headers=mealie_auth).json()["total"] == foods_before
        # One row that is not valid stops the whole change.
        for bad_rows in (
            [{"reference_id": salt_ref, "note": "Wrong"}, {"reference_id": str(uuid4()), "note": "Wrong"}],
            [{"reference_id": salt_ref, "note": "Wrong"}, {"reference_id": flour_ref, "food_id": str(uuid4())}],
            [{"reference_id": salt_ref, "note": "Wrong"}, {"reference_id": flour_ref}],
            [{"reference_id": salt_ref, "note": "Wrong"}, {"reference_id": salt_ref, "note": "Wrong"}],
        ):
            assert _tool(
                client, write_access, "update_recipe_ingredients", {"slug_or_id": parsed_slug, "ingredients": bad_rows}
            ).json()["result"]["isError"], bad_rows
        stored_recipe = client.get(f"/api/recipes/{parsed_slug}", headers=mealie_auth).json()
        assert stored_recipe["recipeIngredient"][1]["note"] == "to taste"
        freezer_meal = client.post(
            "/api/households/mealplans",
            headers=mealie_auth,
            json={"date": "2026-12-12", "recipeId": stored_recipe["id"], "recipeScale": 2},
        )
        assert freezer_meal.status_code == 201, freezer_meal.text
        freezer_meal_id = freezer_meal.json()["id"]
        freezer_package = _tool_result(
            _tool(
                client,
                write_access,
                "add_freezer_item",
                {
                    "item": {"name": "MCP frozen packet", "location": "Main chest", "food_id": food_id},
                },
            )
        )
        frozen_id = freezer_package["id"]
        options = _tool_result(
            _tool(client, write_access, "get_freezer_meal_options", {"meal_plan_id": freezer_meal_id})
        )["ingredients"]
        assert [(ingredient["name"], ingredient["quantity"]) for ingredient in options] == [("MCP flour", 4)]
        _tool_result(
            _tool(
                client,
                write_access,
                "schedule_freezer_item",
                {
                    "item_id": frozen_id,
                    "plan": {"thaw_days": 1, "meal_plan_id": freezer_meal_id},
                },
            )
        )
        shared_inventory = client.get("/api/households/freezer", headers=mealie_auth).json()
        frozen = next(item for item in shared_inventory if item["id"] == frozen_id)
        assert frozen["pullDate"] == "2026-12-11" and frozen["mealPlanId"] == freezer_meal_id
        _tool_result(_tool(client, write_access, "take_out_freezer_item", {"item_id": frozen_id}))
        assert client.delete(f"/api/households/mealplans/{freezer_meal_id}", headers=mealie_auth).status_code == 200

        unlinked_rows = _tool_result(
            _tool(
                client,
                write_access,
                "update_recipe_ingredients",
                {"slug_or_id": parsed_slug, "ingredients": [{"reference_id": flour_ref, "food_id": "", "unit_id": ""}]},
            )
        )["ingredients"]
        assert unlinked_rows[0]["food"] is None and unlinked_rows[0]["originalText"] == "2 cups plain flour"

        today = datetime.now(UTC).date()
        meals = _tool_result(
            _tool(
                client,
                write_access,
                "add_meal_plan_entries",
                {
                    "entries": [
                        {"date": today.isoformat(), "title": "MCP dinner"},
                        {
                            "date": (today + timedelta(days=1)).isoformat(),
                            "recipe_id": recipe["id"],
                            "entry_type": "lunch",
                        },
                    ]
                },
            )
        )["created"]
        assert [meal["entryType"] for meal in meals] == ["dinner", "lunch"]
        assert meals[1]["recipeId"] == recipe["id"]
        before = _tool_result(_tool(client, write_access, "list_meal_plan"))["total"]
        assert _tool(
            client,
            write_access,
            "add_meal_plan_entries",
            {
                "entries": [
                    {"date": today.isoformat(), "title": "Kept out"},
                    {"date": today.isoformat(), "recipe_id": str(uuid4())},
                ]
            },
        ).json()["result"]["isError"]
        assert _tool_result(_tool(client, write_access, "list_meal_plan"))["total"] == before
        changed = _tool_result(
            _tool(
                client,
                write_access,
                "update_meal_plan_entries",
                {
                    "entries": [
                        {"entry_id": meals[0]["id"], "title": "MCP supper"},
                        {"entry_id": meals[1]["id"], "recipe_id": "", "title": "Leftovers"},
                    ]
                },
            )
        )["updated"]
        assert changed[0]["title"] == "MCP supper"
        assert changed[1]["recipeId"] is None and changed[1]["title"] == "Leftovers"
        assert _tool(
            client, write_access, "update_meal_plan_entries", {"entries": [{"entry_id": meals[0]["id"]}]}
        ).json()["result"]["isError"]

        with session_context() as session:
            access_row = session.query(McpToken).filter_by(token_hash=digest(write_access)).one()
            original_expiry = access_row.expires_at
            access_row.expires_at = utcnow() - timedelta(seconds=1)
            session.commit()
        assert _tool(client, write_access, "get_profile").status_code == 401
        with session_context() as session:
            access_row = session.query(McpToken).filter_by(token_hash=digest(write_access)).one()
            access_row.expires_at = original_expiry
            session.commit()
        assert _tool(client, write_access, "get_profile").status_code == 200

        # Even an administrator's MCP grant stays bound to the approved household.
        group = client.get("/api/groups/self", headers=mealie_auth).json()
        other_name = f"MCP other {uuid4().hex[:8]}"
        other_household = client.post(
            "/api/admin/households", json={"name": other_name, "groupId": group["id"]}, headers=mealie_auth
        )
        assert other_household.status_code == 201, other_household.text
        other_email = f"mcp-{uuid4().hex[:12]}@example.com"
        other_user = client.post(
            "/api/admin/users",
            json={
                "fullName": "Other MCP user",
                "username": f"mcp{uuid4().hex[:12]}",
                "email": other_email,
                "password": "other-user-password",
                "group": group["name"],
                "household": other_name,
                "admin": False,
                "tokens": [],
            },
            headers=mealie_auth,
        )
        assert other_user.status_code == 201, other_user.text
        other_login = client.post("/api/auth/token", data={"username": other_email, "password": "other-user-password"})
        assert other_login.status_code == 200
        other_auth = {"Authorization": f"Bearer {other_login.json()['access_token']}"}
        other_recipe = client.post("/api/recipes", json={"name": "Other household secret"}, headers=other_auth)
        assert other_recipe.status_code == 201, other_recipe.text
        other_slug = other_recipe.json()
        search = _tool_result(_tool(client, write_access, "search_recipes", {"search": "Other household secret"}))
        assert all(item["slug"] != other_slug for item in search["items"])
        assert _tool(client, write_access, "get_recipe", {"slug_or_id": other_slug}).json()["result"]["isError"]
        assert _tool(client, write_access, "update_recipe", {"slug_or_id": other_slug, "name": "Wrong"}).json()[
            "result"
        ]["isError"]
        assert _tool(client, write_access, "create_recipe_image_upload", {"slug_or_id": other_slug}).json()["result"][
            "isError"
        ]
        mixed = [{"slug_or_id": recipe["slug"], "name": "Mine"}, {"slug_or_id": other_slug, "name": "Wrong"}]
        assert _tool(client, write_access, "update_recipes", {"recipes": mixed}).json()["result"]["isError"]
        assert _tool(
            client, write_access, "create_recipe_image_uploads", {"slugs_or_ids": [recipe["id"], other_slug]}
        ).json()["result"]["isError"]
        assert _tool(
            client,
            write_access,
            "set_recipe_image_from_url",
            {"slug_or_id": other_slug, "image_url": "https://example.com/image.png"},
        ).json()["result"]["isError"]
        other_stored = client.get(f"/api/recipes/{other_slug}", headers=other_auth).json()
        assert _tool(
            client,
            write_access,
            "update_recipe_ingredients",
            {"slug_or_id": other_slug, "ingredients": [{"reference_id": str(uuid4()), "note": "Wrong"}]},
        ).json()["result"]["isError"]
        assert other_stored["image"] is None
        other_meal = client.post(
            "/api/households/mealplans",
            json={"date": datetime.now(UTC).date().isoformat(), "entry_type": "dinner", "title": "Other dinner"},
            headers=other_auth,
        )
        assert other_meal.status_code == 201, other_meal.text
        other_meal_id = other_meal.json()["id"]
        plans = _tool_result(_tool(client, write_access, "list_meal_plan"))
        assert all(item["id"] != other_meal_id for item in plans["items"])
        mixed_meals = _tool(
            client,
            write_access,
            "update_meal_plan_entries",
            {
                "entries": [
                    {"entry_id": meals[0]["id"], "title": "Wrong"},
                    {"entry_id": other_meal_id, "title": "Wrong"},
                ]
            },
        )
        assert mixed_meals.json()["result"]["isError"]
        plans = _tool_result(_tool(client, write_access, "list_meal_plan"))
        assert all(item["title"] != "Wrong" for item in plans["items"])
        other_list = client.post("/api/households/shopping/lists", json={"name": "Other list"}, headers=other_auth)
        assert other_list.status_code == 201
        other_list_id = other_list.json()["id"]
        lists = _tool_result(_tool(client, write_access, "list_shopping_lists"))
        assert all(item["id"] != other_list_id for item in lists["items"])
        assert _tool(client, write_access, "get_shopping_list", {"list_id": other_list_id}).json()["result"]["isError"]
        assert _tool(
            client, write_access, "add_shopping_items", {"list_id": other_list_id, "items": [{"note": "Wrong"}]}
        ).json()["result"]["isError"]
        other_item = client.post(
            "/api/households/shopping/items",
            json={"shopping_list_id": other_list_id, "note": "Other milk", "quantity": 1},
            headers=other_auth,
        )
        assert other_item.status_code == 201, other_item.text
        other_item_id = other_item.json()["createdItems"][0]["id"]
        own_item_id = _tool_result(_tool(client, write_access, "get_shopping_list", {"list_id": list_id}))["listItems"][
            0
        ]["id"]
        for name, arguments in (
            ("update_shopping_items", {"items": [{"item_id": other_item_id, "note": "Wrong"}]}),
            (
                "update_shopping_items",
                {"items": [{"item_id": own_item_id, "note": "Wrong"}, {"item_id": other_item_id, "checked": True}]},
            ),
            ("delete_shopping_items", {"item_ids": [own_item_id, other_item_id]}),
            ("set_all_shopping_items_checked", {"list_id": other_list_id}),
            ("clear_checked_shopping_items", {"list_id": other_list_id}),
            ("rename_shopping_list", {"list_id": other_list_id, "name": "Wrong"}),
        ):
            assert _tool(client, write_access, name, arguments).json()["result"]["isError"], name
        assert client.get(f"/api/households/shopping/items/{other_item_id}", headers=other_auth).status_code == 200
        own_item = client.get(f"/api/households/shopping/items/{own_item_id}", headers=mealie_auth)
        assert own_item.status_code == 200 and own_item.json()["note"] != "Wrong"
        other_connection = client.put(connection_url, json={"scopes": ["recipes:write"]}, headers=other_auth)
        assert other_connection.status_code == 404

        with session_context() as session:
            user_model = session.get(User, UUID(profile["id"]))
            assert user_model is not None
            original_household = user_model.household_id
            user_model.household_id = UUID(other_household.json()["id"])
            session.commit()
        assert _tool(client, write_access, "get_profile").status_code == 401
        with session_context() as session:
            user_model = session.get(User, UUID(profile["id"]))
            assert user_model is not None
            user_model.household_id = original_household
            user_model.locked_at = utcnow()
            session.commit()
        assert _tool(client, write_access, "get_profile").status_code == 401
        with session_context() as session:
            user_model = session.get(User, UUID(profile["id"]))
            assert user_model is not None
            user_model.locked_at = None
            original_valid_after = user_model.tokens_valid_after
            user_model.tokens_valid_after = utcnow() + timedelta(seconds=1)
            session.commit()
        assert _tool(client, write_access, "get_profile").status_code == 401
        with session_context() as session:
            user_model = session.get(User, UUID(profile["id"]))
            assert user_model is not None
            user_model.tokens_valid_after = original_valid_after
            session.commit()
        assert _tool(client, write_access, "get_profile").status_code == 200

        connections = client.get("/api/users/mcp/connections", headers=mealie_auth)
        assert connections.status_code == 200
        assert client.delete(f"/api/users/mcp/connections/{read_grant_id}", headers=mealie_auth).status_code == 200
        assert client.put(connection_url, json={"scopes": []}, headers=mealie_auth).status_code == 404
        assert _tool(client, access, "get_profile").status_code == 401
        refresh_fields = {
            "grant_type": "refresh_token",
            "refresh_token": write_token.json()["refresh_token"],
            "client_id": client_id,
            "resource": RESOURCE,
        }
        rotated = client.post("/oauth/token", data=refresh_fields)
        assert rotated.status_code == 200, rotated.text
        reused = client.post("/oauth/token", data=refresh_fields)
        assert reused.status_code == 400
        # An immediate replay (client retry, concurrent refresh) is refused without revoking the grant
        assert _tool(client, rotated.json()["access_token"], "get_profile").status_code == 200
        with session_context() as session:
            session.query(McpToken).filter_by(token_hash=digest(refresh_fields["refresh_token"])).update(
                {McpToken.used_at: utcnow() - REFRESH_REUSE_GRACE - timedelta(seconds=1)}
            )
            session.commit()
        assert client.post("/oauth/token", data=refresh_fields).status_code == 400
        assert _tool(client, write_access, "get_profile").status_code == 401
        assert _tool(client, rotated.json()["access_token"], "get_profile").status_code == 401

        revoke_authorization = client.get("/oauth/authorize", params=auth_params, follow_redirects=False)
        revoke_consent = client.get(revoke_authorization.headers["location"])
        revoke_form = _consent_form(revoke_consent.text)
        revoke_approval = client.post(
            "/oauth/consent", data={**revoke_form, "decision": "approve"}, follow_redirects=False
        )
        revoke_code = parse_qs(urlsplit(revoke_approval.headers["location"]).query)["code"][0]
        revoke_tokens = client.post("/oauth/token", data={**token_fields, "code": revoke_code})
        assert revoke_tokens.status_code == 200, revoke_tokens.text
        revoke_access = revoke_tokens.json()["access_token"]
        assert _tool(client, revoke_access, "get_profile").status_code == 200
        revocation = client.post(
            "/oauth/revoke",
            data={"token": revoke_access, "token_type_hint": "access_token", "client_id": client_id},
        )
        assert revocation.status_code == 200, revocation.text
        assert _tool(client, revoke_access, "get_profile").status_code == 401
        assert (
            client.post(
                "/oauth/token",
                data={**refresh_fields, "refresh_token": revoke_tokens.json()["refresh_token"]},
            ).status_code
            == 400
        )
        assert client.put("/api/admin/mcp", json={"enabled": False}, headers=mealie_auth).status_code == 200
        assert _tool(client, write_access, "get_profile").status_code == 404
        assert client.get("/.well-known/oauth-authorization-server").status_code == 404


@mark.parametrize("revoke", [False, True])
def test_mcp_connection_edit_rejects_concurrent_changes(revoke: bool):
    original = ["profile:read", "recipes:read", "shopping:read"]
    with session_context() as session:
        owner = session.query(User).filter_by(email="changeme@example.com").one()
        grant = McpGrant(
            client_id=str(uuid4()),
            user_id=owner.id,
            household_id=owner.household_id,
            scopes_json=json.dumps(original),
        )
        session.add(grant)
        session.flush()
        grant_id = grant.id
        user = PrivateUser.model_construct(id=owner.id)
        session.commit()

    expected = original if revoke else ["profile:read", "shopping:read"]
    with session_context() as session:

        @event.listens_for(session, "do_orm_execute")
        def change_connection(state: ORMExecuteState) -> None:
            if not state.is_update:
                return
            with session_context() as concurrent:
                current = concurrent.get(McpGrant, grant_id)
                assert current is not None
                current.scopes_json = json.dumps(expected)
                if revoke:
                    current.revoked_at = utcnow()
                concurrent.commit()

        with raises(HTTPException) as exc:
            update_mcp_connection(grant_id, McpConnectionUpdate(scopes=["recipes:read"]), user, session)
        assert exc.value.status_code == 409

    with session_context() as session:
        current = session.get(McpGrant, grant_id)
        assert current is not None
        assert json.loads(current.scopes_json) == expected
        assert (current.revoked_at is not None) == revoke


def test_http_base_url_does_not_prevent_mealie_startup(tmp_path):
    result = subprocess.run(
        [
            sys.executable,
            "-c",
            """from mealie.app import app
from mealie.mcp.oauth import validate_enablement_url
assert app is not None
try:
    validate_enablement_url()
except ValueError:
    pass
else:
    raise AssertionError('Remote HTTP must not enable MCP')
""",
        ],
        env={
            **os.environ,
            "BASE_URL": "http://mealie.example.com",
            "DATA_DIR": str(tmp_path),
            "PRODUCTION": "True",
            "TESTING": "True",
        },
        capture_output=True,
        text=True,
        timeout=20,
        check=False,
    )
    assert result.returncode == 0, result.stderr
