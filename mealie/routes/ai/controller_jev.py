from fastapi import HTTPException, Response
from fastapi import status as http

from mealie.routes._base.controller import controller
from mealie.routes._base.permissions import Perm, forbidden, not_found, require
from mealie.routes._base.routers import UserAPIRouter
from mealie.routes.recipe._base import BaseRecipeController
from mealie.schema.ai.jev import (
    JevOrganizersOut,
    JevPantryPlanOut,
    JevPantryPlanRequest,
    JevRecipeDraft,
    JevRecipeMatch,
    JevSearchRequest,
    JevSettingsUpdate,
)
from mealie.schema.recipe.recipe import RecipeSummary
from mealie.services.ai.jev import JevError, JevService, encrypt_key
from mealie.services.ai.jev_pantry import pantry_plan

router = UserAPIRouter(prefix="/ai/jev", tags=["AI: Jev"])


@controller(router)
class JevController(BaseRecipeController):
    @router.put("/settings", status_code=http.HTTP_204_NO_CONTENT, dependencies=[require(Perm.GROUP_MANAGE)])
    def update_settings(self, data: JevSettingsUpdate) -> Response:
        key = data.api_key.get_secret_value().strip() if data.api_key is not None else None
        if key is not None and (not key or len(key) > 1024 or not key.isascii() or not key.isprintable() or " " in key):
            raise HTTPException(http.HTTP_422_UNPROCESSABLE_CONTENT, "Enter a valid TypeSafe API key.")
        self.repos.group_ai_provider_settings.set_jev_key(encrypt_key(key) if key else None)
        return Response(status_code=http.HTTP_204_NO_CONTENT)

    @router.post("/settings/test", status_code=http.HTTP_204_NO_CONTENT, dependencies=[require(Perm.GROUP_MANAGE)])
    async def test_settings(self) -> Response:
        """Send TypeSafe one small question with the saved key, so a bad key shows up here and not mid-feature."""
        jev = self.jev()
        self.session.close()
        try:
            await jev.test_key()
        except JevError as exc:
            raise HTTPException(http.HTTP_502_BAD_GATEWAY, str(exc)) from exc
        return Response(status_code=http.HTTP_204_NO_CONTENT)

    def jev(self) -> JevService:
        try:
            return JevService(self.repos.group_ai_provider_settings.get_jev_key())
        except JevError as exc:
            raise HTTPException(http.HTTP_503_SERVICE_UNAVAILABLE, str(exc)) from exc

    @router.post("/search", response_model=list[JevRecipeMatch])
    async def search(self, data: JevSearchRequest) -> list[JevRecipeMatch]:
        jev = self.jev()
        candidates = self.group_recipes.get_search_candidates()
        self.session.close()
        try:
            return await jev.search(data.prompt, candidates)
        except JevError as exc:
            raise HTTPException(http.HTTP_502_BAD_GATEWAY, str(exc)) from exc

    @router.post("/pantry-plan", response_model=JevPantryPlanOut)
    async def plan_from_pantry(self, data: JevPantryPlanRequest) -> JevPantryPlanOut:
        jev = self.jev()
        try:
            return await pantry_plan(jev, self.repos, self.group_recipes, self.household_id, data)
        except JevError as exc:
            raise HTTPException(http.HTTP_502_BAD_GATEWAY, str(exc)) from exc

    @router.post("/recipes/{slug}/organizers", response_model=JevOrganizersOut)
    async def suggest_organizers(self, slug: str, data: JevRecipeDraft) -> JevOrganizersOut:
        if self.group_recipes.get_one(slug, "slug", override_schema=RecipeSummary) is None:
            raise not_found("Recipe not found")
        if not self.service.can_update([slug]):
            raise forbidden("Permission Denied")
        jev = self.jev()
        categories = self.repos.categories.get_all()
        tags = self.repos.tags.get_all()
        self.session.close()
        try:
            return await jev.suggest_organizers(data, categories, tags)
        except JevError as exc:
            raise HTTPException(http.HTTP_502_BAD_GATEWAY, str(exc)) from exc
