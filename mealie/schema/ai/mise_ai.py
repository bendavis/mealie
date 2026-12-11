from datetime import date
from enum import StrEnum
from typing import Literal
from uuid import UUID

from pydantic import BaseModel

from mealie.schema._mealie.mealie_model import MealieModel, MealieOutModel


class AskAiProvider(StrEnum):
    api = "api"
    claude = "claude"
    codex = "codex"
    agy = "agy"


class McpSettingRequest(BaseModel):
    enabled: bool | None = None
    ask_ai_provider: AskAiProvider | None = None
    acp_owner_only: bool | None = None


class McpSettingResponse(BaseModel):
    enabled: bool
    url: str | None
    configuration_error: str | None
    ask_ai_provider: AskAiProvider
    acp_owner_only: bool
    acp_scope_configured: bool
    acp_status: Literal["disabled", "starting", "running", "restarting", "unavailable"]
    acp_configuration_error: str | None


class AiChatToolStatus(StrEnum):
    pending = "pending"
    in_progress = "in_progress"
    completed = "completed"
    failed = "failed"


class AiChatToolCall(MealieOutModel):
    id: str
    title: str | None = None
    status: AiChatToolStatus = AiChatToolStatus.pending


class AiChatMessage(MealieOutModel):
    role: Literal["user", "assistant"]
    text: str
    tool_calls: list[AiChatToolCall] = []
    attachments: list[str] = []


class AiChatPermission(MealieOutModel):
    id: str
    kind: Literal["mcp", "web_search"]
    title: str


class AiChatPermissionUpdate(MealieModel):
    allow: bool


class AiChatState(MealieOutModel):
    provider: AskAiProvider
    messages: list[AiChatMessage] = []
    busy: bool = False
    permission: AiChatPermission | None = None
    active_tool_calls: list[AiChatToolCall] = []
    supports_images: bool = False


class AiScreenContext(MealieModel):
    view: str = "home"
    recipe_slug: str | None = None
    recipe_servings: int | None = None
    shopping_list_id: UUID | None = None
    shopping_list_name: str | None = None
    mentioned_tags: list[str] = []


class AiChatRequest(MealieModel):
    message: str
    context: AiScreenContext = AiScreenContext()


class AiToolExecution(MealieOutModel):
    tool: str
    summary: str


class AiChatResponse(MealieOutModel):
    reply: str
    tools_used: list[AiToolExecution] = []
    tool_calls: list[AiChatToolCall] = []
    mutated: bool = False
    navigate_to: str | None = None


class IngredientNutritionCostItem(MealieOutModel):
    ingredient: str
    calories: int
    protein_g: float
    carbs_g: float
    fat_g: float
    estimated_cost_usd: float


class RecipeNutritionCostOut(MealieOutModel):
    servings: int
    calories_per_serving: int
    protein_g: float
    carbs_g: float
    fat_g: float
    estimated_cost_per_serving_usd: float
    estimated_total_cost_usd: float
    breakdown: list[IngredientNutritionCostItem] = []


class RecipeTwistRequest(MealieModel):
    prompt: str


class RecipeTwistOut(MealieOutModel):
    suggested_title: str
    added_ingredients: list[str] = []
    added_steps: list[str] = []
    notes: str = ""


class OrganizeFixItem(MealieOutModel):
    original: str
    normalized_quantity: float | None = None
    normalized_unit: str | None = None
    normalized_food: str
    reason: str


class StepIngredientLinkPreview(MealieOutModel):
    step_index: int
    ingredient_indices: list[int] = []
    detected_duration_seconds: int | None = None


class RecipeOrganizeOut(MealieOutModel):
    fixes: list[OrganizeFixItem] = []
    step_links: list[StepIngredientLinkPreview] = []
    applied: bool = False


class RecipeGenerateImageRequest(MealieModel):
    style: Literal["editorial", "moody", "daylight"] = "editorial"


class RecipeGenerateImageOut(MealieOutModel):
    recipe_slug: str
    prompt_used: str
    image_updated: bool


class SmartFillSuggestion(MealieOutModel):
    target_date: date
    recipe_id: UUID
    recipe_slug: str
    recipe_name: str
    reused_ingredients: list[str] = []
    match_score: int
    estimated_savings_usd: float


class SmartFillOut(MealieOutModel):
    detected_leftovers: list[str] = []
    suggestions: list[SmartFillSuggestion] = []
