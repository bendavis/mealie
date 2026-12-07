from datetime import date
from typing import Literal
from uuid import UUID

from mealie.schema._mealie.mealie_model import MealieModel, MealieOutModel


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
