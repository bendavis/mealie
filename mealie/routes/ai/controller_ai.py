from functools import cached_property

from fastapi import HTTPException, status

from mealie.routes._base.base_controllers import BaseUserController
from mealie.routes._base.controller import controller
from mealie.routes._base.routers import UserAPIRouter
from mealie.schema.ai.mise_ai import (
    AiChatRequest,
    AiChatResponse,
    RecipeGenerateImageOut,
    RecipeGenerateImageRequest,
    RecipeNutritionCostOut,
    RecipeOrganizeOut,
    RecipeTwistOut,
    RecipeTwistRequest,
    SmartFillOut,
)
from mealie.services.ai.mise_ai_service import MiseAiService

router = UserAPIRouter(prefix="/ai", tags=["AI: Kitchen Assistant"])


@controller(router)
class MiseAiController(BaseUserController):
    @cached_property
    def service(self) -> MiseAiService:
        return MiseAiService(self.group_id, self.household_id, self.user.id, self.repos)

    @router.post("/chat", response_model=AiChatResponse)
    async def chat(self, payload: AiChatRequest):
        """Screen-context-aware Kitchen Assistant backed by local Mealie tools + BYOK LLM."""
        return await self.service.chat(payload)

    @router.post("/recipes/{slug}/compute-nutrition", response_model=RecipeNutritionCostOut)
    def compute_nutrition(self, slug: str):
        """Estimates per-serving macros and grocery cost breakdown from recipe ingredients."""
        recipe = self.repos.recipes.get_one(slug, "slug")
        if not recipe:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="Recipe not found")
        return self.service.compute_nutrition_and_cost(recipe)

    @router.post("/recipes/{slug}/twist", response_model=RecipeTwistOut)
    def twist_recipe(self, slug: str, payload: RecipeTwistRequest):
        """Generates an AI culinary twist diff preview for forking or updating a recipe."""
        recipe = self.repos.recipes.get_one(slug, "slug")
        if not recipe:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="Recipe not found")
        return self.service.twist_recipe(recipe, payload.prompt)

    @router.post("/recipes/{slug}/organize", response_model=RecipeOrganizeOut)
    def organize_recipe(self, slug: str, apply: bool = False):
        """Normalizes broken unit/food splits and maps ingredients + timers to recipe steps."""
        recipe = self.repos.recipes.get_one(slug, "slug")
        if not recipe:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="Recipe not found")
        return self.service.organize_recipe(recipe, apply=apply)

    @router.post("/recipes/{slug}/generate-image", response_model=RecipeGenerateImageOut)
    async def generate_image(self, slug: str, payload: RecipeGenerateImageRequest | None = None):
        """Generates a recipe photo using the group's configured OpenAI BYOK API key."""
        recipe = self.repos.recipes.get_one(slug, "slug")
        if not recipe:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="Recipe not found")
        try:
            return await self.service.generate_recipe_image(recipe, style=(payload.style if payload else "editorial"))
        except ValueError as e:
            raise HTTPException(status.HTTP_400_BAD_REQUEST, detail=str(e)) from e

    @router.post("/mealplan/smart-fill", response_model=SmartFillOut)
    def smart_fill_mealplan(self):
        """Suggests recipes for open calendar days that reuse leftovers from planned meals."""
        return self.service.smart_fill_mealplan()
