from collections.abc import AsyncIterator
from concurrent.futures import ThreadPoolExecutor
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi.testclient import TestClient
from mcp.types import CallToolResult, ListToolsResult, Tool
from pytest import MonkeyPatch

from mealie.schema.recipe.recipe_ingredient import IngredientFoodSave
from mealie.services.household_services import open_food_facts
from tests.utils import TestUser, api_routes
from tests.utils.factories import random_string


def test_barcode_lookup_and_pantry_permissions(
    api_client: TestClient,
    admin_token: dict[str, str],
    unique_user: TestUser,
    h2_user: TestUser,
    g2_user: TestUser,
    unprivileged_user: TestUser,
    tmp_path: Path,
    monkeypatch: MonkeyPatch,
) -> None:
    path = tmp_path / "open-food-facts.key"
    monkeypatch.setattr(open_food_facts, "_credential_path", lambda: path)
    token = "test-access-token"
    barcode = "0012345678905"
    name = f"Test Oats {random_string(10)}"
    settings = api_routes.admin_open_food_facts
    pantry = api_routes.households_pantry_foods
    lookup = api_routes.households_pantry_barcodes_barcode

    class ProductSession:
        async def list_tools(self) -> ListToolsResult:
            return ListToolsResult(tools=[Tool(name="get_products", input_schema={"type": "object"})])

        async def call_tool(self, tool: str, arguments: dict) -> CallToolResult:
            assert tool == "get_products" and arguments["prices_per_product"] == 0
            match = (
                {"name": name, "brands": "Test Brand", "quantity": "500 g"}
                if barcode in arguments["barcodes"]
                else None
            )
            return CallToolResult(
                content=[],
                structured_content={"data": {"products": [{"product": match}]}, "source": "Open Food Facts"},
            )

    @asynccontextmanager
    async def session(access_token: str) -> AsyncIterator[ProductSession]:
        if access_token != token:
            raise open_food_facts.OpenFoodFactsError("Invalid token")
        yield ProductSession()

    monkeypatch.setattr(open_food_facts, "_session", session)
    assert api_client.get(lookup(barcode)).status_code == 401
    assert api_client.get(lookup(barcode), headers=unique_user.token).status_code == 503
    assert api_client.put(settings, headers=unique_user.token, json={"credential": token}).status_code == 403
    assert api_client.get(settings, headers=admin_token).json() == {"configured": False}

    response = api_client.put(
        settings, headers=admin_token, json={"credential": token, "credentialType": "access_token"}
    )
    assert response.status_code == 200, response.text
    assert response.json() == {"configured": True}
    assert token.encode() not in path.read_bytes()
    rejected = api_client.put(
        settings, headers=admin_token, json={"credential": "invalid", "credentialType": "access_token"}
    )
    assert rejected.status_code == 400
    assert api_client.get(settings, headers=admin_token).json() == {"configured": True}

    response = api_client.get(lookup(barcode), headers=unique_user.token)
    assert response.status_code == 200, response.text
    assert response.json()["barcode"] == barcode
    assert response.json()["name"] == name
    assert response.json()["details"]["quantity"] == "500 g"
    assert api_client.get(lookup("1234"), headers=unique_user.token).status_code == 404
    assert api_client.get(lookup("12abc"), headers=unique_user.token).status_code == 422
    assert api_client.post(pantry, headers=unprivileged_user.token, json={"name": name}).status_code == 403

    def add_food() -> str:
        response = api_client.post(pantry, headers=unique_user.token, json={"name": name})
        assert response.status_code == 200, response.text
        return response.json()["id"]

    with ThreadPoolExecutor(max_workers=2) as pool:
        food_id, repeated_id = pool.map(lambda _: add_food(), range(2))
    assert food_id == repeated_id
    assert (
        api_client.get(api_routes.households_pantry_statuses, headers=unique_user.token).json()["statuses"][food_id]
        == "in_stock"
    )
    assert (
        food_id not in api_client.get(api_routes.households_pantry_statuses, headers=h2_user.token).json()["statuses"]
    )

    response = api_client.post(pantry, headers=unprivileged_user.token, json={"name": name.lower()})
    assert response.status_code == 200, response.text
    assert response.json()["id"] == food_id
    response = api_client.post(pantry, headers=g2_user.token, json={"name": name})
    assert response.status_code == 403, response.text
    foreign_food = g2_user.repos.ingredient_foods.create(IngredientFoodSave(name=name, group_id=g2_user.group_id))
    response = api_client.post(pantry, headers=g2_user.token, json={"name": name})
    assert response.status_code == 200, response.text
    assert response.json()["id"] == str(foreign_food.id) != food_id

    assert api_client.delete(settings, headers=admin_token).json() == {"configured": False}
    assert api_client.get(lookup(barcode), headers=unique_user.token).status_code == 503
