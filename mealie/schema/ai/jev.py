from datetime import date
from typing import Annotated
from uuid import UUID

from pydantic import Field, SecretStr, StringConstraints

from mealie.schema._mealie.mealie_model import MealieModel, MealieOutModel
from mealie.schema.recipe.recipe_organizers import CategoryOut, TagOut


class JevSettingsUpdate(MealieModel):
    api_key: SecretStr | None


class JevSearchRequest(MealieModel):
    prompt: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=500)]


class JevRecipeMatch(MealieOutModel):
    name: str
    slug: str
    probability: float


class JevRecipeDraft(MealieModel):
    name: str
    ingredients: list[str] = Field(max_length=500)


class JevOrganizersOut(MealieOutModel):
    categories: list[CategoryOut]
    tags: list[TagOut]


class JevPantryPlanRequest(MealieModel):
    start_date: date = Field(le=date(9999, 12, 25))
    prompt: str = Field(default="", max_length=500)
    max_minutes: int | None = Field(default=None, gt=0, le=1440)


class JevPantrySuggestion(JevRecipeMatch):
    recipe_id: UUID
    date: date
    pantry_foods: list[str]
    low_stock_foods: list[str]


class JevPantryPlanOut(MealieOutModel):
    open_dates: list[date]
    pantry_available: bool
    suggestions: list[JevPantrySuggestion]


class JevDuplicateRecipe(MealieOutModel):
    name: str
    slug: str
