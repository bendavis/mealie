import json
from datetime import date, timedelta

import httpx
from fastapi.testclient import TestClient
from pytest import MonkeyPatch

from mealie.schema.recipe.recipe_ingredient import ParsedIngredient
from mealie.services.ai.jev import API_URL, JevService
from mealie.services.parser_services.ingredient_parser import BruteForceParser
from tests.utils import TestUser, api_routes

KEY = "jev-test-key"


def fake_jev_client(service: JevService) -> httpx.AsyncClient:
    def evaluate(request: httpx.Request) -> httpx.Response:
        assert str(request.url) == API_URL
        assert request.headers["Authorization"] == f"Bearer {KEY}"
        payload = json.loads(request.content)
        state = payload["state"]
        assert all(question["type"] == "noul" for question in payload["questions"].values())
        if "search_request" in state:
            assert state["search_request"].casefold() == "fruity and acidic fish"
            assert all("Excluded" not in recipe["name"] for recipe in state["recipes"].values())
            scores = {
                key: 0.94 if "lime" in recipe["ingredients"] else 0.15 for key, recipe in state["recipes"].items()
            }
        elif "request" in state:
            assert "spinach" in state["request"]
            assert all("Pantry Test Slow" not in recipe["name"] for recipe in state["recipes"].values())
            scores = dict.fromkeys(payload["questions"], 0.92)
        elif "imported" in state:
            assert state["imported"]["method"]
            scores = dict.fromkeys(payload["questions"], 0.97)
        elif "line_0" in state:
            scores = {
                key: (
                    0.95
                    if state["line_0"]["foods"].get("food_" + key.rsplit("_", 1)[-1]) == "Dragonfruit Test"
                    else 0.05
                )
                for key in payload["questions"]
            }
        else:
            assert "lime" in state["ingredients"]
            scores = {
                key: 0.7 if "Midpoint" in question["instructions"] else 0.71
                for key, question in payload["questions"].items()
            }
        return httpx.Response(200, json={"answers": {key: {"type": "noul", "noul": p} for key, p in scores.items()}})

    return httpx.AsyncClient(
        headers={"Authorization": f"Bearer {service.key}"},
        transport=httpx.MockTransport(evaluate),
    )


def create_recipe(client: TestClient, headers: dict[str, str], name: str, ingredient: str) -> str:
    response = client.post("/api/recipes", headers=headers, json={"name": name})
    assert response.status_code == 201, response.text
    slug = response.json()
    response = client.patch(
        f"/api/recipes/{slug}",
        headers=headers,
        json={"recipeIngredient": [{"note": ingredient, "originalText": ingredient}]},
    )
    assert response.status_code == 200, response.text
    return slug


def test_jev_recipes_search_and_edit(
    api_client: TestClient,
    admin_token: dict[str, str],
    unique_user: TestUser,
    monkeypatch: MonkeyPatch,
) -> None:
    monkeypatch.setattr(JevService, "_client", fake_jev_client)
    response = api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": KEY})
    assert response.status_code == 204, response.text
    try:
        group = api_client.get("/api/groups/self", headers=admin_token).json()
        assert group["aiProviderSettings"]["jevConfigured"]
        assert KEY not in json.dumps(group)

        matching = create_recipe(api_client, admin_token, "Jev Test Salmon", "salmon and lime")
        later = create_recipe(api_client, admin_token, "Jev Test Pasta", "pasta and cheese")
        excluded = create_recipe(api_client, unique_user.token, "Excluded Jev Test Fish", "fish and lime")

        for organizer, name in (("categories", "Jev Test Fish"), ("tags", "Jev Test Citrus"), ("tags", "Midpoint")):
            response = api_client.post(f"/api/organizers/{organizer}", headers=admin_token, json={"name": name})
            assert response.status_code == 201, response.text

        response = api_client.post(
            api_routes.ai_jev_search, headers=admin_token, json={"prompt": "fruity and acidic fish"}
        )
        assert response.status_code == 200, response.text
        results = [item for item in response.json() if item["slug"] in (matching, later)]
        assert [(item["slug"], item["probability"]) for item in results] == [(matching, 0.94), (later, 0.15)]
        assert (
            api_client.post(
                api_routes.ai_jev_search, headers=unique_user.token, json={"prompt": "fruity and acidic fish"}
            ).status_code
            == 503
        )

        other_group = api_client.post(
            api_routes.ai_jev_recipes_slug_organizers(excluded),
            headers=admin_token,
            json={"name": "Other group fish", "ingredients": ["lime", "fish"]},
        )
        assert other_group.status_code == 404

        response = api_client.post(
            api_routes.ai_jev_recipes_slug_organizers(matching),
            headers=admin_token,
            json={"name": "Updated draft salmon", "ingredients": ["lime", "salmon"]},
        )
        assert response.status_code == 200, response.text
        assert "Jev Test Fish" in {item["name"] for item in response.json()["categories"]}
        assert "Jev Test Citrus" in {item["name"] for item in response.json()["tags"]}
        assert "Midpoint" not in {item["name"] for item in response.json()["tags"]}
        saved_recipe = api_client.get(f"/api/recipes/{matching}", headers=admin_token).json()
        assert saved_recipe["tags"] == []
        assert saved_recipe["recipeCategory"] == []
    finally:
        assert api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": None}).status_code == 204

    group = api_client.get("/api/groups/self", headers=admin_token).json()
    assert not group["aiProviderSettings"]["jevConfigured"]


def test_jev_pantry_first_plan(api_client: TestClient, admin_token: dict[str, str], monkeypatch: MonkeyPatch) -> None:
    monkeypatch.setattr(JevService, "_client", fake_jev_client)
    assert api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": KEY}).status_code == 204
    try:
        food = api_client.post("/api/foods", headers=admin_token, json={"name": "Pantry Test Spinach"}).json()
        pasta = create_recipe(api_client, admin_token, "Pantry Test Pasta", "spinach")
        slow = create_recipe(api_client, admin_token, "Pantry Test Slow", "spinach")
        for slug, seconds in ((pasta, 1200), (slow, 7200)):
            response = api_client.patch(
                f"/api/recipes/{slug}",
                headers=admin_token,
                json={"totalTimeSeconds": seconds, "recipeIngredient": [{"food": food, "note": "spinach"}]},
            )
            assert response.status_code == 200, response.text

        start = date(2030, 6, 1)
        occupied = api_client.post(
            "/api/households/mealplans",
            headers=admin_token,
            json={
                "date": start.isoformat(),
                "entryType": "dinner",
                "title": "Already planned",
            },
        )
        assert occupied.status_code == 201, occupied.text
        data = {"startDate": start.isoformat(), "maxMinutes": 30, "prompt": "Light dinner with spinach"}
        for status in ("low", "in_stock"):
            stock = api_client.put(
                f"/api/households/pantry/{food['id']}/status", headers=admin_token, json={"status": status}
            )
            assert stock.status_code == 200, stock.text
            response = api_client.post("/api/ai/jev/pantry-plan", headers=admin_token, json=data)
            assert response.status_code == 200, response.text
            plan = response.json()
            assert plan["openDates"][0] == (start + timedelta(days=1)).isoformat()
            if status == "low":
                assert not plan["pantryAvailable"]
                assert not plan["suggestions"]
            else:
                assert plan["pantryAvailable"]
                assert [(s["slug"], s["pantryFoods"]) for s in plan["suggestions"]] == [
                    (pasta, ["Pantry Test Spinach"])
                ]
    finally:
        api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": None})


def test_jev_duplicate_import_can_continue(
    api_client: TestClient, admin_token: dict[str, str], monkeypatch: MonkeyPatch
) -> None:
    monkeypatch.setattr(JevService, "_client", fake_jev_client)
    assert api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": KEY}).status_code == 204
    try:
        slug = create_recipe(api_client, admin_token, "Jev Duplicate Tomato Soup", "three tomatoes")
        current = api_client.get(f"/api/recipes/{slug}", headers=admin_token).json()
        current["recipeInstructions"] = [{"text": "Cook the tomatoes and blend."}]
        draft = {"data": json.dumps(current), "checkDuplicates": True}
        response = api_client.post("/api/recipes/create/html-or-json/stream", headers=admin_token, json=draft)
        assert response.status_code == 200, response.text
        assert "event: duplicate" in response.text
        assert slug in response.text
        assert "event: done" not in response.text
        response = api_client.post(
            "/api/recipes/create/html-or-json", headers=admin_token, json={**draft, "checkDuplicates": False}
        )
        assert response.status_code == 201, response.text
        assert response.json() != slug
    finally:
        api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": None})


def test_jev_matches_an_unresolved_parsed_food(
    api_client: TestClient, admin_token: dict[str, str], monkeypatch: MonkeyPatch
) -> None:
    monkeypatch.setattr(JevService, "_client", fake_jev_client)

    async def parse(_: BruteForceParser, ingredients: list[str]) -> list[ParsedIngredient]:
        return [
            ParsedIngredient(input=ingredient, ingredient={"food": {"name": "dragonfruit chunks"}})
            for ingredient in ingredients
        ]

    monkeypatch.setattr(BruteForceParser, "parse", parse)
    assert api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": KEY}).status_code == 204
    try:
        food = api_client.post("/api/foods", headers=admin_token, json={"name": "Dragonfruit Test"}).json()
        response = api_client.post(
            "/api/parser/ingredients",
            headers=admin_token,
            json={"parser": "brute", "ingredients": ["1 cup dragonfruit chunks"]},
        )
        assert response.status_code == 200, response.text
        assert response.json()[0]["ingredient"]["food"]["id"] == food["id"]
    finally:
        api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": None})


def test_jev_key_test(api_client: TestClient, admin_token: dict[str, str], monkeypatch: MonkeyPatch) -> None:
    api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": None})
    response = api_client.post(api_routes.ai_jev_settings_test, headers=admin_token)
    assert response.status_code == 503
    assert "API key" in response.json()["detail"]

    response = api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": KEY})
    assert response.status_code == 204, response.text

    def accepting_client(service: JevService) -> httpx.AsyncClient:
        def evaluate(request: httpx.Request) -> httpx.Response:
            questions = json.loads(request.content)["questions"]
            return httpx.Response(200, json={"answers": {key: {"type": "noul", "noul": 0.9} for key in questions}})

        return httpx.AsyncClient(transport=httpx.MockTransport(evaluate))

    monkeypatch.setattr(JevService, "_client", accepting_client)
    response = api_client.post(api_routes.ai_jev_settings_test, headers=admin_token)
    assert response.status_code == 204, response.text

    def rejecting_client(service: JevService) -> httpx.AsyncClient:
        return httpx.AsyncClient(transport=httpx.MockTransport(lambda request: httpx.Response(401)))

    monkeypatch.setattr(JevService, "_client", rejecting_client)
    response = api_client.post(api_routes.ai_jev_settings_test, headers=admin_token)
    assert response.status_code == 502
    assert "rejected" in response.json()["detail"]

    api_client.put(api_routes.ai_jev_settings, headers=admin_token, json={"apiKey": None})
