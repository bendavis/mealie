from functools import cached_property
from typing import Annotated

from fastapi import File, Form, HTTPException, Response, UploadFile, status
from pydantic import ValidationError

from mealie.mcp.oauth import ask_ai_provider_for_user
from mealie.routes._base.base_controllers import BaseUserController
from mealie.routes._base.controller import controller
from mealie.routes._base.routers import UserAPIRouter
from mealie.schema.ai.mise_ai import (
    AiChatPermissionUpdate,
    AiChatRequest,
    AiChatResponse,
    AiChatState,
    AskAiProvider,
    RecipeGenerateImageOut,
    RecipeGenerateImageRequest,
    RecipeNutritionCostOut,
    RecipeOrganizeOut,
    RecipeTwistOut,
    RecipeTwistRequest,
    SmartFillOut,
)
from mealie.services.ai.ask_ai_acp import ask_ai_acp
from mealie.services.ai.mise_ai_service import ImageGenerationError, MiseAiService

router = UserAPIRouter(prefix="/ai", tags=["AI: Kitchen Assistant"])


@controller(router)
class MiseAiController(BaseUserController):
    @cached_property
    def service(self) -> MiseAiService:
        return MiseAiService(self.group_id, self.household_id, self.user.id, self.repos)

    @cached_property
    def chat_provider(self) -> AskAiProvider:
        return ask_ai_provider_for_user(self.session, self.user.id, self.household_id)

    @router.post("/chat", response_model=AiChatResponse)
    async def chat(self, payload: AiChatRequest):
        """Screen-context-aware Kitchen Assistant backed by local Mealie tools + BYOK LLM."""
        if self.chat_provider == AskAiProvider.api:
            return await self.service.chat(payload)
        self.session.close()
        return await ask_ai_acp.chat(self.user, self.chat_provider, payload)

    @router.post("/chat/images", response_model=AiChatResponse)
    async def chat_with_images(
        self, payload: Annotated[str, Form()], images: Annotated[list[UploadFile], File()]
    ) -> AiChatResponse:
        """Send one or more photos to an image-capable ACP agent."""
        if self.chat_provider == AskAiProvider.api:
            raise HTTPException(422, "Photo attachments require an image-capable ACP agent.")
        try:
            request = AiChatRequest.model_validate_json(payload)
        except ValidationError as exc:
            raise HTTPException(422, "The Ask AI message is invalid.") from exc
        self.session.close()
        return await ask_ai_acp.chat(self.user, self.chat_provider, request, uploads=images)

    @router.get("/chat", response_model=AiChatState)
    async def chat_state(self) -> AiChatState:
        return ask_ai_acp.state(self.user, self.chat_provider)

    @router.delete("/chat", status_code=status.HTTP_204_NO_CONTENT)
    async def reset_chat(self) -> Response:
        if self.chat_provider != AskAiProvider.api:
            await ask_ai_acp.reset(self.user)
        return Response(status_code=status.HTTP_204_NO_CONTENT)

    @router.post("/chat/permissions/{permission_id}", status_code=status.HTTP_204_NO_CONTENT)
    async def answer_chat_permission(self, permission_id: str, payload: AiChatPermissionUpdate) -> Response:
        if self.chat_provider == AskAiProvider.api or self.chat_provider != ask_ai_acp.provider:
            raise HTTPException(404, "This Ask AI permission request has expired.")
        ask_ai_acp.answer_permission(self.user, permission_id, payload.allow)
        return Response(status_code=status.HTTP_204_NO_CONTENT)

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
        except ImageGenerationError as e:
            raise HTTPException(status.HTTP_502_BAD_GATEWAY, detail=str(e)) from e
        except ValueError as e:
            raise HTTPException(status.HTTP_400_BAD_REQUEST, detail=str(e)) from e

    @router.post("/mealplan/smart-fill", response_model=SmartFillOut)
    def smart_fill_mealplan(self):
        """Suggests recipes for open calendar days that reuse leftovers from planned meals."""
        return self.service.smart_fill_mealplan()
