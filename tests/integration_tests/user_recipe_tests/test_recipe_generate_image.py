import httpx
from fastapi.testclient import TestClient
from pytest import MonkeyPatch

from tests.utils import api_routes
from tests.utils.factories import random_string
from tests.utils.fixture_schemas import TestUser


def _create_provider(api_client: TestClient, user: TestUser, name: str, key: str) -> str:
    response = api_client.post(
        api_routes.groups_ai_providers_providers,
        json={"name": name, "model": "gpt-4o", "apiKey": key, "baseUrl": f"https://{name}.example.com/v1"},
        headers=user.token,
    )
    assert response.status_code == 200, response.text
    return response.json()["id"]


def _patch_images_api(monkeypatch: MonkeyPatch, response: httpx.Response) -> list[dict]:
    calls: list[dict] = []

    async def fake_post(self, url, **kwargs):
        calls.append({"url": url, **kwargs})
        response.request = httpx.Request("POST", url)
        return response

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post)
    return calls


def test_generate_image_reports_provider_error(api_client: TestClient, unique_user: TestUser, monkeypatch: MonkeyPatch):
    """A provider rejecting the request is a 502 with its message, not a bare 500 that reads as "no API key"."""
    _create_provider(api_client, unique_user, "first", "sk-first")
    default_id = _create_provider(api_client, unique_user, "chosen", "sk-chosen")
    response = api_client.put(
        api_routes.groups_ai_providers_settings,
        json={"defaultProviderId": default_id, "audioProviderId": None, "imageProviderId": None},
        headers=unique_user.token,
    )
    assert response.status_code == 200, response.text
    slug = api_client.post(api_routes.recipes, json={"name": random_string()}, headers=unique_user.token).json()

    calls = _patch_images_api(
        monkeypatch,
        httpx.Response(403, json={"error": {"message": "Your organization must be verified to use gpt-image-1"}}),
    )
    response = api_client.post(
        api_routes.ai_recipes_slug_generate_image(slug), json={"style": "editorial"}, headers=unique_user.token
    )

    assert response.status_code == 502
    detail = response.json()["detail"]
    assert "chosen" in detail
    assert "HTTP 403" in detail
    assert "must be verified" in detail
    assert calls[0]["url"] == "https://chosen.example.com/v1/images/generations"
    assert calls[0]["headers"]["Authorization"] == "Bearer sk-chosen"


def test_generate_image_reports_unreachable_provider(
    api_client: TestClient, unique_user: TestUser, monkeypatch: MonkeyPatch
):
    _create_provider(api_client, unique_user, "offline", "sk-offline")
    slug = api_client.post(api_routes.recipes, json={"name": random_string()}, headers=unique_user.token).json()

    async def fail(self, url, **kwargs):
        raise httpx.ConnectError("connection refused")

    monkeypatch.setattr(httpx.AsyncClient, "post", fail)
    response = api_client.post(api_routes.ai_recipes_slug_generate_image(slug), headers=unique_user.token)

    assert response.status_code == 502
    assert response.json()["detail"].startswith("Could not reach ")


def test_generate_image_reports_timeout(api_client: TestClient, unique_user: TestUser, monkeypatch: MonkeyPatch):
    _create_provider(api_client, unique_user, "slow", "sk-slow")
    slug = api_client.post(api_routes.recipes, json={"name": random_string()}, headers=unique_user.token).json()

    async def time_out(self, url, **kwargs):
        raise httpx.ReadTimeout("")

    monkeypatch.setattr(httpx.AsyncClient, "post", time_out)
    response = api_client.post(api_routes.ai_recipes_slug_generate_image(slug), headers=unique_user.token)

    assert response.status_code == 502
    detail = response.json()["detail"]
    assert "did not finish the photo within" in detail
    assert "example.com" not in detail


def test_generate_image_reports_non_image_response(
    api_client: TestClient, unique_user: TestUser, monkeypatch: MonkeyPatch
):
    _create_provider(api_client, unique_user, "chatonly", "sk-chat")
    slug = api_client.post(api_routes.recipes, json={"name": random_string()}, headers=unique_user.token).json()
    _patch_images_api(monkeypatch, httpx.Response(200, text="<html>not an API</html>"))

    response = api_client.post(api_routes.ai_recipes_slug_generate_image(slug), headers=unique_user.token)

    assert response.status_code == 502
    assert "not with an image API response" in response.json()["detail"]
