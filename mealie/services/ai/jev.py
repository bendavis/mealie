import asyncio
import base64
import hashlib
from itertools import batched
from typing import Literal

import httpx
from cryptography.fernet import Fernet, InvalidToken
from pydantic import BaseModel, Field, ValidationError

from mealie.core.config import get_app_settings
from mealie.repos.repository_recipes import RecipeSearchCandidate
from mealie.schema.ai.jev import JevOrganizersOut, JevRecipeDraft, JevRecipeMatch
from mealie.schema.recipe.recipe_organizers import CategoryOut, TagOut

API_URL = "https://api.typesafe.ai/v1/systemone"
MODEL = "jev-latest"
ORGANIZER_THRESHOLD = 0.7
SEARCH_BATCH_SIZE = 16
ORGANIZER_BATCH_SIZE = 48
CONCURRENT_REQUESTS = 4


class JevError(Exception):
    pass


class NoulAnswer(BaseModel):
    type: Literal["noul"]
    noul: float = Field(ge=0, le=1)


class JevResponse(BaseModel):
    answers: dict[str, NoulAnswer]


def _key_cipher() -> Fernet:
    digest = hashlib.sha256(f"mealie:jev:{get_app_settings().SECRET}".encode()).digest()
    return Fernet(base64.urlsafe_b64encode(digest))


def encrypt_key(key: str) -> str:
    return _key_cipher().encrypt(key.encode()).decode()


def _recipe_state(name: str, ingredients: list[str]) -> dict[str, str]:
    return {"name": name[:500], "ingredients": "\n".join(ingredients)[:5000]}


class JevService:
    def __init__(self, encrypted_key: str | None) -> None:
        if not encrypted_key:
            raise JevError("Set a Jev API key in Group Settings to use this feature.")
        try:
            self.key = _key_cipher().decrypt(encrypted_key.encode()).decode()
        except InvalidToken as exc:
            raise JevError("Save the Jev API key again in Group Settings.") from exc

    def _client(self) -> httpx.AsyncClient:
        return httpx.AsyncClient(headers={"Authorization": f"Bearer {self.key}"}, timeout=25)

    async def _evaluate(self, client: httpx.AsyncClient, state: dict, questions: dict[str, str]) -> dict[str, float]:
        try:
            response = await client.post(
                API_URL,
                json={
                    "model": MODEL,
                    "state": state,
                    "questions": {
                        key: {"type": "noul", "instructions": question} for key, question in questions.items()
                    },
                },
            )
            response.raise_for_status()
            result = JevResponse.model_validate_json(response.content)
        except httpx.HTTPStatusError as exc:
            if exc.response.status_code in (401, 403):
                raise JevError("TypeSafe rejected the Jev API key. Check Group Settings.") from exc
            if exc.response.status_code == 429:
                raise JevError("TypeSafe rate limit reached. Try again shortly.") from exc
            raise JevError("TypeSafe could not evaluate this request.") from exc
        except httpx.RequestError as exc:
            raise JevError("Could not reach TypeSafe. Try again shortly.") from exc
        except ValidationError as exc:
            raise JevError("TypeSafe returned an invalid evaluation.") from exc
        if result.answers.keys() != questions.keys():
            raise JevError("TypeSafe returned an incomplete evaluation.")
        return {key: answer.noul for key, answer in result.answers.items()}

    async def test_key(self) -> None:
        await self.evaluate({"name": "Tomato soup"}, {"is_food": "Is this a food?"})

    async def evaluate(self, state: dict, questions: dict[str, str]) -> dict[str, float]:
        if not questions:
            return {}
        async with self._client() as client:
            return await self._evaluate(client, state, questions)

    async def _score_recipes(
        self, client: httpx.AsyncClient, prompt: str, recipes: tuple[RecipeSearchCandidate, ...]
    ) -> list[JevRecipeMatch]:
        candidates = {f"recipe_{i}": recipe for i, recipe in enumerate(recipes)}
        scores = await self._evaluate(
            client,
            {
                "search_request": prompt,
                "recipes": {key: _recipe_state(recipe.name, recipe.ingredients) for key, recipe in candidates.items()},
            },
            {key: f"Does the recipe at `recipes.{key}` match the user's `search_request`?" for key in candidates},
        )
        return [
            JevRecipeMatch(name=recipe.name, slug=recipe.slug, probability=scores[key])
            for key, recipe in candidates.items()
        ]

    async def search(self, prompt: str, recipes: list[RecipeSearchCandidate]) -> list[JevRecipeMatch]:
        matches: list[JevRecipeMatch] = []
        async with self._client() as client:
            for batches in batched(
                batched(recipes, SEARCH_BATCH_SIZE, strict=False), CONCURRENT_REQUESTS, strict=False
            ):
                results = await asyncio.gather(
                    *(self._score_recipes(client, prompt, batch) for batch in batches), return_exceptions=True
                )
                for result in results:
                    if isinstance(result, BaseException):
                        raise result
                    matches.extend(result)
        return sorted(matches, key=lambda item: (-item.probability, item.name.casefold(), item.slug))

    async def suggest_organizers(
        self, recipe: JevRecipeDraft, categories: list[CategoryOut], tags: list[TagOut]
    ) -> JevOrganizersOut:
        questions = {
            **{f"category_{item.id}": f"Does the category «{item.name}» describe this recipe?" for item in categories},
            **{f"tag_{item.id}": f"Does the tag «{item.name}» describe this recipe?" for item in tags},
        }
        scores: dict[str, float] = {}
        async with self._client() as client:
            for batch in batched(questions.items(), ORGANIZER_BATCH_SIZE, strict=False):
                scores.update(await self._evaluate(client, _recipe_state(recipe.name, recipe.ingredients), dict(batch)))
        return JevOrganizersOut(
            categories=[item for item in categories if scores[f"category_{item.id}"] > ORGANIZER_THRESHOLD],
            tags=[item for item in tags if scores[f"tag_{item.id}"] > ORGANIZER_THRESHOLD],
        )
