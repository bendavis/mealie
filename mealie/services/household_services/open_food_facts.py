import asyncio
import base64
import hashlib
import secrets
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from pathlib import Path
from tempfile import NamedTemporaryFile
from typing import Any
from urllib.parse import parse_qs, urlsplit

import httpx
import httpx2
from cryptography.fernet import Fernet, InvalidToken
from mcp.client.session import ClientSession
from mcp.client.streamable_http import streamable_http_client
from mcp.types import TextContent
from pydantic import BaseModel, JsonValue, TypeAdapter, ValidationError

from mealie.core.config import get_app_dirs, get_app_settings
from mealie.schema.household.pantry import PantryProductOut

PRODUCTS_TOOL = "get_products"
REDIRECT_URI = "http://127.0.0.1/mealie-open-food-facts"
LOGIN_COOKIE = "__Host-off-login"
_validate_object = TypeAdapter(dict[str, JsonValue])


class OpenFoodFactsError(Exception):
    pass


class OpenFoodFactsNotConfigured(OpenFoodFactsError):
    pass


def _origin() -> str:
    """The Open Food Facts server, from the OPENFOODFACTS_URL setting."""
    url = get_app_settings().OPENFOODFACTS_URL
    if not url:
        raise OpenFoodFactsNotConfigured("Set OPENFOODFACTS_URL on the Mealie server to use Open Food Facts.")
    return url.rstrip("/")


def _mcp_url() -> str:
    return f"{_origin()}/mcp"


class ProductMatch(BaseModel):
    product: dict[str, Any] | None


class ProductResults(BaseModel):
    products: list[ProductMatch]


class BarcodeResults(BaseModel):
    data: ProductResults
    source: str


def _credential_path() -> Path:
    return get_app_dirs().DATA_DIR / "open-food-facts.key.local.txt"


def _cipher() -> Fernet:
    digest = hashlib.sha256(f"mealie:open-food-facts:{get_app_settings().SECRET}".encode()).digest()
    return Fernet(base64.urlsafe_b64encode(digest))


def _stored_token() -> str:
    try:
        return _cipher().decrypt(_credential_path().read_bytes()).decode()
    except FileNotFoundError as exc:
        raise OpenFoodFactsNotConfigured("Connect Open Food Facts in Mealie Site Settings.") from exc
    except InvalidToken, OSError, UnicodeError:
        raise OpenFoodFactsError("Save the Open Food Facts credential again in Site Settings.") from None


def _store_token(token: str) -> None:
    path = _credential_path()
    with NamedTemporaryFile(dir=path.parent, delete_on_close=False) as file:
        file.write(_cipher().encrypt(token.encode()))
        file.close()
        Path(file.name).replace(path)


async def _exchange_password(password: str) -> str:
    verifier, state = secrets.token_urlsafe(32), secrets.token_urlsafe(32)
    challenge = base64.urlsafe_b64encode(hashlib.sha256(verifier.encode()).digest()).decode().rstrip("=")
    async with httpx.AsyncClient(base_url=_origin(), timeout=10, follow_redirects=False) as client:
        registration = await client.post(
            "/oauth/register",
            json={"redirect_uris": [REDIRECT_URI], "token_endpoint_auth_method": "none"},
        )
        registration.raise_for_status()
        client_id = registration.json()["client_id"]
        query = {
            "client_id": client_id,
            "redirect_uri": REDIRECT_URI,
            "response_type": "code",
            "state": state,
            "scope": "food:read",
            "resource": _mcp_url(),
            "code_challenge": challenge,
            "code_challenge_method": "S256",
        }
        login_page = await client.get("/oauth/authorize", params=query)
        login_page.raise_for_status()
        csrf = client.cookies.get(LOGIN_COOKIE)
        if not csrf:
            raise OpenFoodFactsError("Open Food Facts did not return a sign-in session.")
        login = await client.post("/oauth/authorize", params=query, data={"csrf": csrf, "password": password})
        if login.status_code in {200, 401}:
            raise OpenFoodFactsError("Open Food Facts rejected the sign-in password.")
        if login.status_code != 303:
            raise OpenFoodFactsError("Open Food Facts could not complete the sign-in.")
        callback = urlsplit(login.headers["Location"])
        params = parse_qs(callback.query)
        if callback._replace(query="").geturl() != REDIRECT_URI or params.get("state") != [state]:
            raise OpenFoodFactsError("Open Food Facts returned an invalid sign-in response.")
        exchange = await client.post(
            "/oauth/token",
            data={
                "grant_type": "authorization_code",
                "code": params["code"][0],
                "client_id": client_id,
                "redirect_uri": REDIRECT_URI,
                "code_verifier": verifier,
                "resource": _mcp_url(),
            },
        )
        exchange.raise_for_status()
        token = exchange.json()["access_token"]
        if not isinstance(token, str) or not token:
            raise OpenFoodFactsError("Open Food Facts did not return an access token.")
        return token


@asynccontextmanager
async def _session(token: str) -> AsyncIterator[ClientSession]:
    try:
        async with (
            asyncio.timeout(20),
            httpx2.AsyncClient(headers={"Authorization": f"Bearer {token}"}, timeout=10) as client,
            streamable_http_client(_mcp_url(), http_client=client) as transport,
            ClientSession(*transport) as session,
        ):
            await session.initialize()
            yield session
    except Exception:
        raise OpenFoodFactsError("Open Food Facts is unavailable or rejected the access token.") from None


class OpenFoodFactsService:
    @staticmethod
    def configured() -> bool:
        return _credential_path().is_file()

    @staticmethod
    async def connect(credential: str, *, use_password: bool) -> None:
        try:
            token = await _exchange_password(credential) if use_password else credential.strip()
        except httpx.HTTPError, KeyError, ValueError, IndexError:
            raise OpenFoodFactsError("Could not sign in to Open Food Facts.") from None
        async with _session(token) as session:
            tools = await session.list_tools()
        if not any(tool.name == PRODUCTS_TOOL for tool in tools.tools):
            raise OpenFoodFactsError("Open Food Facts did not offer the product lookup tool.")
        _store_token(token)

    @staticmethod
    def disconnect() -> None:
        _credential_path().unlink(missing_ok=True)

    @staticmethod
    async def get_products(arguments: dict[str, Any]) -> dict[str, JsonValue]:
        async with _session(_stored_token()) as session:
            result = await session.call_tool(PRODUCTS_TOOL, arguments)
        if result.is_error:
            raise OpenFoodFactsError("Open Food Facts could not complete the product lookup.")
        if result.structured_content is not None:
            return result.structured_content
        for block in result.content:
            if isinstance(block, TextContent):
                try:
                    return _validate_object.validate_json(block.text)
                except ValidationError:
                    continue
        raise OpenFoodFactsError("Open Food Facts returned an invalid product response.")

    @classmethod
    async def lookup_barcode(cls, barcode: str) -> PantryProductOut | None:
        barcodes = [barcode]
        if len(barcode) == 12:
            barcodes.append(f"0{barcode}")
        elif len(barcode) == 13 and barcode.startswith("0"):
            barcodes.append(barcode[1:])
        results = await cls.get_products({"barcodes": barcodes, "prices_per_product": 0})
        try:
            parsed = BarcodeResults.model_validate(results)
        except ValidationError:
            raise OpenFoodFactsError("Open Food Facts returned an invalid barcode response.") from None
        for match in parsed.data.products:
            product = match.product
            if product is None:
                continue
            name = product.get("name")
            if not isinstance(name, str) or not name.strip() or "\x00" in name:
                continue
            return PantryProductOut(
                barcode=barcode,
                name=name.strip()[:255],
                brands=_optional_text(product.get("brands")),
                quantity=_optional_text(product.get("quantity")),
                details=product,
                source=parsed.source,
            )
        return None


def _optional_text(value: object) -> str | None:
    return (value.strip() or None) if isinstance(value, str) else None
