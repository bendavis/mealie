"""Curated task-oriented Mealie tools, each scoped to the authenticated household."""

import asyncio
import logging
from collections.abc import Iterator
from contextlib import contextmanager
from datetime import UTC, date, datetime
from datetime import date as Date
from typing import Any, Literal
from uuid import UUID, uuid4

from fastapi import HTTPException
from mcp.server.auth.middleware.auth_context import get_access_token
from mcp.types import ToolAnnotations
from PIL import UnidentifiedImageError
from pydantic import BaseModel, ConfigDict, Field

from mealie.db.db_setup import session_context
from mealie.db.models.users.users import User
from mealie.lang.providers import get_locale_provider
from mealie.mcp.server import mcp
from mealie.repos.all_repositories import get_repositories
from mealie.repos.repository_factory import AllRepositories
from mealie.repos.repository_generic import RepositoryGeneric
from mealie.schema.ai.mise_ai import AskAiProvider
from mealie.schema.household.freezer import (
    FreezerItemCreate,
    FreezerItemOut,
    FreezerMealIngredientOut,
    FreezerScheduleUpdate,
)
from mealie.schema.household.group_shopping_list import (
    ShoppingListAddRecipeParamsBulk,
    ShoppingListCreate,
    ShoppingListItemCreate,
    ShoppingListItemOut,
    ShoppingListItemsCollectionOut,
    ShoppingListItemUpdateBulk,
    ShoppingListOut,
)
from mealie.schema.household.household import HouseholdOut
from mealie.schema.meal_plan.new_meal import PlanEntryOut, PlanEntrySave, PlanEntryType
from mealie.schema.recipe.recipe import RecipeCreate, RecipeDraft, RecipeOut, RecipeSummary
from mealie.schema.recipe.recipe_ingredient import (
    IngredientFoodOut,
    IngredientFoodSave,
    IngredientUnitOut,
    IngredientUnitSave,
    RecipeIngredient,
    RegisteredParser,
)
from mealie.schema.recipe.recipe_nutrition import Nutrition
from mealie.schema.recipe.recipe_organizers import (
    CategoryDraft,
    CategorySave,
    TagDraft,
    TagSave,
    ToolDraft,
    ToolSave,
)
from mealie.schema.recipe.recipe_timeline_events import RecipeTimelineEventCreate, TimelineEventType
from mealie.schema.recipe.request_helpers import RecipeDuplicate
from mealie.schema.response.pagination import PaginationQuery
from mealie.schema.user import PrivateUser
from mealie.schema.user.user import UserRatingSave
from mealie.services.household_services.freezer import FreezerService
from mealie.services.household_services.household_service import HouseholdService
from mealie.services.household_services.shopping_lists import ShoppingListService
from mealie.services.parser_services import get_parser
from mealie.services.recipe.recipe_data_service import InvalidDomainError, NotAnImageError, RecipeDataService
from mealie.services.recipe.recipe_service import RecipeService
from mealie.services.scraper.scraped_extras import ScraperContext
from mealie.services.scraper.scraper import create_from_html

TOOL_SCOPES = {
    "get_profile": "profile:read",
    "search_recipes": "recipes:read",
    "get_recipe": "recipes:read",
    "create_recipe": "recipes:write",
    "create_recipes": "recipes:write",
    "update_recipe": "recipes:write",
    "update_recipes": "recipes:write",
    "update_recipe_nutrition": "recipes:write",
    "delete_recipes": "recipes:write",
    "duplicate_recipe": "recipes:write",
    "import_recipe_from_url": "recipes:write",
    "set_recipe_last_made": "recipes:write",
    "set_recipe_rating": "recipes:write",
    "parse_ingredients": "recipes:read",
    "list_recipe_organizers": "recipes:read",
    "list_want_to_try": "recipes:read",
    "set_recipes_want_to_try": "recipes:write",
    "create_recipe_image_upload": "recipes:write",
    "create_recipe_image_uploads": "recipes:write",
    "set_recipe_image_from_url": "recipes:write",
    "set_recipe_images_from_urls": "recipes:write",
    "list_foods": "recipes:read",
    "list_units": "recipes:read",
    "update_recipe_ingredients": "recipes:write",
    "list_meal_plan": "mealplans:read",
    "add_meal_plan_entry": "mealplans:write",
    "add_meal_plan_entries": "mealplans:write",
    "update_meal_plan_entry": "mealplans:write",
    "update_meal_plan_entries": "mealplans:write",
    "delete_meal_plan_entries": "mealplans:write",
    "set_meal_plan_entry_cooked": "mealplans:write",
    "list_freezer_items": "freezer:read",
    "get_freezer_meal_options": "freezer:read",
    "add_freezer_item": "freezer:write",
    "add_freezer_items": "freezer:write",
    "update_freezer_item": "freezer:write",
    "update_freezer_items": "freezer:write",
    "schedule_freezer_item": "freezer:write",
    "schedule_freezer_items": "freezer:write",
    "take_out_freezer_item": "freezer:write",
    "take_out_freezer_items": "freezer:write",
    "list_pantry_items": "pantry:read",
    "set_pantry_stock_status": "pantry:write",
    "set_pantry_stock_statuses": "pantry:write",
    "list_shopping_lists": "shopping:read",
    "get_shopping_list": "shopping:read",
    "add_shopping_item": "shopping:write",
    "add_shopping_items": "shopping:write",
    "update_shopping_item": "shopping:write",
    "set_shopping_item_checked": "shopping:write",
    "delete_shopping_item": "shopping:write",
    "update_shopping_items": "shopping:write",
    "delete_shopping_items": "shopping:write",
    "set_all_shopping_items_checked": "shopping:write",
    "clear_checked_shopping_items": "shopping:write",
    "create_shopping_list": "shopping:write",
    "rename_shopping_list": "shopping:write",
    "delete_shopping_list": "shopping:write",
    "add_recipes_to_shopping_list": "shopping:write",
}

READ = ToolAnnotations(read_only_hint=True, destructive_hint=False, open_world_hint=False)
WRITE = ToolAnnotations(read_only_hint=False, destructive_hint=False, open_world_hint=False)
UPDATE = ToolAnnotations(read_only_hint=False, destructive_hint=True, open_world_hint=False)
logger = logging.getLogger("mealie.mcp")


class McpProfile(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: str
    name: str | None = None
    email: str | None = None
    nickname: str | None = None


def _tool_meta(name: str) -> dict[str, Any]:
    meta: dict[str, Any] = {"securitySchemes": [{"type": "oauth2", "scopes": [TOOL_SCOPES[name]]}]}
    if name == "get_profile":
        meta["openai/profile"] = True
    return meta


@contextmanager
def _context(required_scope: str) -> Iterator[tuple[PrivateUser, AllRepositories, HouseholdOut]]:
    token = get_access_token()
    if not token or required_scope not in token.scopes or not token.subject:
        raise PermissionError(f"Missing required MCP scope: {required_scope}")
    with session_context() as session:
        user_model = session.get(User, UUID(token.subject))
        if not user_model or str(user_model.household_id) != (token.claims or {}).get("household_id"):
            raise PermissionError("Mealie household access has changed")
        user = PrivateUser.model_validate(user_model)
        repos = get_repositories(session, group_id=user.group_id, household_id=user.household_id)
        household = repos.households.get_one(user.household_id)
        if household is None:
            raise PermissionError("Mealie household is unavailable")
        yield user, repos, household


def _page(page: int, per_page: int) -> PaginationQuery:
    if page < 1 or not 1 <= per_page <= 100:
        raise ValueError("page must be positive and per_page must be between 1 and 100")
    return PaginationQuery(page=page, per_page=per_page)


def _is_uuid(value: str) -> bool:
    try:
        UUID(value)
        return True
    except ValueError:
        return False


def _summary(item, url: str | None = None) -> dict:
    result = item.model_dump(mode="json", by_alias=True)
    if url:
        result["url"] = url
    return result


@mcp.tool(
    description="Identify the connected Mealie account and household.", annotations=READ, meta=_tool_meta("get_profile")
)
def get_profile() -> McpProfile:
    with _context("profile:read") as (user, _, __):
        return McpProfile(id=str(user.id), name=user.full_name, email=user.email, nickname=user.household)


@mcp.tool(
    description=(
        "Search recipes in the connected household. Set missing_nutrition=True to find recipes "
        "missing calories/protein."
    ),
    annotations=READ,
    meta=_tool_meta("search_recipes"),
)
def search_recipes(
    search: str = "",
    page: int = 1,
    per_page: int = 25,
    missing_nutrition: bool = False,
) -> dict:
    from mealie.mcp.oauth import public_base_url

    with _context("recipes:read") as (user, repos, _):
        found = repos.recipes.by_user(user.id).page_all(
            _page(page, per_page), override=RecipeSummary, search=search or None
        )
        items = found.items
        if missing_nutrition:
            items = [
                r
                for r in items
                if not r.nutrition
                or (not (r.nutrition.calories or "").strip() and not (r.nutrition.protein_content or "").strip())
            ]
        return {
            "page": found.page,
            "total": len(items) if missing_nutrition else found.total,
            "items": [_summary(recipe, f"{public_base_url()}/g/{user.group_slug}/r/{recipe.slug}") for recipe in items],
        }


@mcp.tool(
    description=(
        "Read a recipe by its slug or ID in the connected household. Each ingredient row has a referenceId, "
        "which update_recipe_ingredients uses to identify the row."
    ),
    annotations=READ,
    meta=_tool_meta("get_recipe"),
)
def get_recipe(slug_or_id: str) -> dict:
    from mealie.mcp.oauth import public_base_url

    with _context("recipes:read") as (user, repos, household):
        if not (
            repos.recipes.get_one(slug_or_id, "id")
            if _is_uuid(slug_or_id)
            else repos.recipes.get_one(slug_or_id, "slug")
        ):
            raise ValueError("Recipe not found in this household")
        recipe = RecipeService(repos, user, household, get_locale_provider("en-US")).get_one(slug_or_id)
        return _summary(recipe, f"{public_base_url()}/g/{user.group_slug}/r/{recipe.slug}")


NutritionPatch = dict[str, str | int | float | None]


class IngredientRow(BaseModel):
    model_config = ConfigDict(extra="forbid")

    reference_id: str | None = Field(
        None,
        description=(
            "Keep an existing ingredient row: its referenceId from get_recipe. Leave it out to add a new row. "
            "Fields you leave out on a kept row keep their values."
        ),
    )
    title: str | None = Field(
        None, description="A section heading shown above this row, e.g. 'For the sauce'. An empty string removes it."
    )
    quantity: float | None = Field(None, ge=0, description="The amount. Use 0 for no amount.")
    unit: str | None = Field(
        None,
        description=(
            "A unit by name, abbreviation, or alias, e.g. 'cup' or 'tbsp'. It matches one of the group's units, "
            "or a new unit is created. An empty string removes the unit."
        ),
    )
    unit_id: str | None = Field(None, description="A unit ID from list_units, in place of unit.")
    food: str | None = Field(
        None,
        description=(
            "A food by name, plural name, or alias, e.g. 'flour'. It matches one of the group's foods, "
            "or a new food is created. An empty string removes the food."
        ),
    )
    food_id: str | None = Field(None, description="A food ID from list_foods, in place of food.")
    note: str | None = Field(
        None,
        description=(
            "Text after the food, e.g. 'finely chopped'. A row with only a note, e.g. '2 cups flour', "
            "is shown as written. An empty string clears it."
        ),
    )
    original_text: str | None = Field(None, description="The line as the source wrote it, e.g. '2 cups plain flour'.")


class InstructionStep(BaseModel):
    model_config = ConfigDict(extra="forbid")

    id: str | None = Field(
        None,
        description=(
            "Keep an existing step: its id from get_recipe or from the last create or update result. Mealie gives "
            "steps new ids each time a recipe is saved. Leave it out to add a new step."
        ),
    )
    title: str | None = Field(None, description="A section heading shown above this step. An empty string removes it.")
    summary: str | None = Field(None, description="A short summary of the step.")
    text: str | None = Field(None, description="The step's text. Required for a new step.")
    ingredient_reference_ids: list[str] | None = Field(
        None, description="Link ingredient rows to this step by their referenceIds from get_recipe."
    )
    ingredient_numbers: list[int] | None = Field(
        None,
        description=(
            "Link ingredient rows to this step by their 1-based position in the recipe's ingredient list after this "
            "call, e.g. for rows that are new in this call. Given with ingredient_reference_ids, both are linked. "
            "On a kept step, leave both out to keep its links."
        ),
    )
    duration_seconds: int | None = Field(None, ge=0, description="A timer for the step, in seconds. 0 removes it.")


class RecipeNoteInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    title: str = ""
    text: str


class RecipeSettingsChange(BaseModel):
    model_config = ConfigDict(extra="forbid")

    public: bool | None = None
    show_nutrition: bool | None = None
    show_assets: bool | None = None
    landscape_view: bool | None = None
    disable_comments: bool | None = None
    locked: bool | None = None


class RecipeFields(BaseModel):
    """Every part of a recipe a user can edit on its page. Leave a field out to keep its value."""

    model_config = ConfigDict(extra="forbid")

    name: str | None = None
    description: str | None = None
    recipe_servings: float | None = Field(None, ge=0, description="How many servings the recipe makes. 0 clears it.")
    recipe_yield_quantity: float | None = Field(None, ge=0, description="The yield amount, e.g. 24. 0 clears it.")
    recipe_yield: str | None = Field(None, description="What the yield counts, e.g. 'cookies'.")
    total_time_minutes: int | None = Field(None, ge=0, description="0 clears it.")
    prep_time_minutes: int | None = Field(None, ge=0, description="0 clears it.")
    perform_time_minutes: int | None = Field(None, ge=0, description="Cooking time. 0 clears it.")
    org_url: str | None = Field(None, description="The recipe's source URL. An empty string clears it.")
    tags: list[str] | None = Field(
        None, description="Replace the recipe's tags with these names. A tag that does not exist is created."
    )
    categories: list[str] | None = Field(
        None, description="Replace the recipe's categories with these names. A category that does not exist is created."
    )
    tools: list[str] | None = Field(
        None, description="Replace the recipe's tools, e.g. 'Stand mixer'. A tool that does not exist is created."
    )
    ingredients: list[IngredientRow] | None = Field(
        None,
        description=(
            "The recipe's whole ingredient list, in order. Rows with a reference_id are kept and changed, rows "
            "without one are added, and existing rows you leave out are removed. An empty list removes every row."
        ),
    )
    instructions: list[InstructionStep] | None = Field(
        None,
        description=(
            "The recipe's whole list of steps, in order. Steps with an id are kept and changed, steps without one "
            "are added, and existing steps you leave out are removed. An empty list removes every step."
        ),
    )
    notes: list[RecipeNoteInput] | None = Field(None, description="Replace the recipe's notes.")
    nutrition: NutritionPatch | None = Field(
        None,
        description="Per-serving nutrition facts to change, e.g. {'calories': '420'}. Leave a fact out to keep it.",
    )
    settings: RecipeSettingsChange | None = Field(None, description="Recipe settings to change.")

    def has_changes(self) -> bool:
        return any(getattr(self, field) is not None for field in RecipeFields.model_fields)


class RecipeChange(RecipeFields):
    slug_or_id: str


class NewRecipe(RecipeFields):
    name: str


class RecipeImageUrl(BaseModel):
    model_config = ConfigDict(extra="forbid")

    slug_or_id: str
    image_url: str


MAX_IMAGE_BATCH = 20
IMAGE_DOWNLOADS = 4
ORGANIZER_FIELDS = {"tags": "tags", "categories": "recipe_category", "tools": "tools"}
TIME_FIELDS = {
    "total_time_minutes": "total_time",
    "prep_time_minutes": "prep_time",
    "perform_time_minutes": "perform_time",
}


def _recipe_name(name: str) -> str:
    if not name.strip() or len(name) > 250:
        raise ValueError("Recipe name must be 1 to 250 characters")
    return name.strip()


def _recipe_link(user: PrivateUser, slug: str) -> str:
    from mealie.mcp.oauth import public_base_url

    return f"{public_base_url()}/g/{user.group_slug}/r/{slug}"


class _Names:
    """Find the group's foods, units, and organizers by name, creating the ones that do not exist.

    With dry=True nothing is created, so a whole call can be checked before it writes anything.
    """

    def __init__(self, user: PrivateUser, repos: AllRepositories, dry: bool) -> None:
        self.user = user
        self.repos = repos
        self.dry = dry
        self.created: dict[str, list[str]] = {}
        self._foods: list[IngredientFoodOut] | None = None
        self._units: list[IngredientUnitOut] | None = None
        self._organizers: dict[str, list] = {}

    def _note_created(self, kind: str, name: str) -> None:
        self.created.setdefault(kind, []).append(name)

    def food(self, name: str) -> dict | None:
        if self._foods is None:
            self._foods = self.repos.ingredient_foods.page_all(PaginationQuery(page=1, per_page=-1)).items
        term = _normalize(name)
        for food in self._foods:
            if term in (_normalize(value) for value in _food_names(food)):
                return food.model_dump()
        if self.dry:
            return None
        created = self.repos.ingredient_foods.create(IngredientFoodSave(name=name.strip(), group_id=self.user.group_id))
        self._foods.append(created)
        self._note_created("foods", created.name)
        return created.model_dump()

    def unit(self, name: str) -> dict | None:
        if self._units is None:
            self._units = self.repos.ingredient_units.page_all(PaginationQuery(page=1, per_page=-1)).items
        term = _normalize(name)
        for unit in self._units:
            if term in (_normalize(value) for value in _unit_names(unit)):
                return unit.model_dump()
        if self.dry:
            return None
        created = self.repos.ingredient_units.create(IngredientUnitSave(name=name.strip(), group_id=self.user.group_id))
        self._units.append(created)
        self._note_created("units", created.name)
        return created.model_dump()

    def organizers(self, kind: str, names: list[str]) -> list[dict]:
        repo = _organizer_repos(self.repos)[kind]
        if kind not in self._organizers:
            self._organizers[kind] = repo.page_all(PaginationQuery(page=1, per_page=-1)).items
        known = self._organizers[kind]
        found: list[dict] = []
        seen: set[str] = set()
        for name in names:
            term = _normalize(name)
            if not term or len(name) > 250:
                raise ValueError(f"Each of {kind} must be 1 to 250 characters")
            match = next((item for item in known if term in (_normalize(item.name), _normalize(item.slug))), None)
            if match is None:
                if self.dry:
                    continue
                save = {
                    "tags": TagSave,
                    "categories": CategorySave,
                    "tools": ToolSave,
                }[kind](name=name.strip(), group_id=self.user.group_id)
                match = repo.create(save)
                known.append(match)
                self._note_created(kind, match.name)
            if str(match.id) not in seen:
                seen.add(str(match.id))
                found.append(match.model_dump())
        return found


def _apply_ingredients(data: dict, rows: list[IngredientRow], repos: AllRepositories, names: _Names) -> None:
    existing = {UUID(str(row["reference_id"])): row for row in data["recipe_ingredient"]}
    result: list[dict] = []
    seen: set[UUID] = set()
    for position, change in enumerate(rows, start=1):
        label = change.reference_id or f"new row {position}"
        if change.unit is not None and change.unit_id is not None:
            raise ValueError(f"Give unit or unit_id, not both, for ingredient {label}")
        if change.food is not None and change.food_id is not None:
            raise ValueError(f"Give food or food_id, not both, for ingredient {label}")
        if change.reference_id:
            reference_id = _uuid(change.reference_id, "reference_id")
            if reference_id in seen:
                raise ValueError(f"Each ingredient row may occur only once in one call: {change.reference_id}")
            if reference_id not in existing:
                raise ValueError(f"Ingredient not found on this recipe: {change.reference_id}")
            row = dict(existing[reference_id])
            changes_text = any(
                value is not None
                for value in (change.quantity, change.unit, change.unit_id, change.food, change.food_id, change.note)
            )
            if changes_text and not row.get("original_text") and change.original_text is None:
                row["original_text"] = _ingredient_text(row)
        else:
            if not any(
                (value or "").strip() for value in (change.note, change.food, change.food_id, change.original_text)
            ):
                raise ValueError(f"Ingredient {label} needs a food or a note")
            reference_id = uuid4()
            row = {
                "reference_id": reference_id,
                "quantity": 0,
                "unit": None,
                "food": None,
                "note": "",
                "title": None,
                "original_text": None,
            }
        seen.add(reference_id)
        if change.title is not None:
            row["title"] = change.title or None
        if change.quantity is not None:
            row["quantity"] = change.quantity
        if change.unit_id is not None:
            row["unit"] = _unit(repos, change.unit_id).model_dump() if change.unit_id else None
        if change.unit is not None:
            row["unit"] = names.unit(change.unit) if change.unit.strip() else None
        if change.food_id is not None:
            row["food"] = _food(repos, change.food_id).model_dump() if change.food_id else None
        if change.food is not None:
            row["food"] = names.food(change.food) if change.food.strip() else None
        if change.note is not None:
            row["note"] = change.note
        if change.original_text is not None:
            row["original_text"] = change.original_text or None
        if not row.get("food") and not row.get("unit") and not (row.get("note") or "").strip():
            # A new row named only by original text is shown as written.
            row["note"] = row.get("original_text") or ""
        row["display"] = ""
        result.append(row)
    data["recipe_ingredient"] = result


def _apply_instructions(data: dict, steps: list[InstructionStep]) -> None:
    existing = {UUID(str(step["id"])): step for step in data["recipe_instructions"] if step.get("id")}
    ingredient_ids = [UUID(str(row["reference_id"])) for row in data["recipe_ingredient"]]
    result: list[dict] = []
    seen: set[UUID] = set()
    for position, change in enumerate(steps, start=1):
        if change.id:
            step_id = _uuid(change.id, "step id")
            if step_id in seen:
                raise ValueError(f"Each step may occur only once in one call: {change.id}")
            if step_id not in existing:
                raise ValueError(f"Step not found on this recipe: {change.id}")
            step = dict(existing[step_id])
        else:
            if not (change.text or "").strip():
                raise ValueError(f"New step {position} needs text")
            step_id = uuid4()
            step = {
                "id": step_id,
                "title": "",
                "summary": "",
                "text": "",
                "ingredient_references": [],
                "note_references": [],
            }
        seen.add(step_id)
        if change.text is not None:
            if not change.text.strip():
                raise ValueError(f"Step {position} needs text")
            step["text"] = change.text
        if change.title is not None:
            step["title"] = change.title
        if change.summary is not None:
            step["summary"] = change.summary
        if change.duration_seconds is not None:
            step["duration_seconds"] = change.duration_seconds or None
        if change.ingredient_reference_ids is not None or change.ingredient_numbers is not None:
            linked: list[UUID] = []
            for raw in change.ingredient_reference_ids or []:
                reference_id = _uuid(raw, "ingredient reference id")
                if reference_id not in ingredient_ids:
                    raise ValueError(f"Step {position} links an ingredient that is not on the recipe: {raw}")
                linked.append(reference_id)
            for number in change.ingredient_numbers or []:
                if not 1 <= number <= len(ingredient_ids):
                    raise ValueError(
                        f"Step {position} links ingredient {number}, but the recipe has {len(ingredient_ids)}"
                    )
                linked.append(ingredient_ids[number - 1])
            step["ingredient_references"] = [{"reference_id": ref} for ref in dict.fromkeys(linked)]
        result.append(step)
    data["recipe_instructions"] = result


def _apply_fields(data: dict, fields: RecipeFields, repos: AllRepositories, names: _Names) -> None:
    """Write the fields that are set onto a recipe's data, as RecipeDraft reads it."""
    if fields.name is not None:
        data["name"] = _recipe_name(fields.name)
    if fields.description is not None:
        data["description"] = fields.description
    if fields.recipe_servings is not None:
        data["recipe_servings"] = fields.recipe_servings
    if fields.recipe_yield_quantity is not None:
        data["recipe_yield_quantity"] = fields.recipe_yield_quantity
    if fields.recipe_yield is not None:
        data["recipe_yield"] = fields.recipe_yield or None
    for field, target in TIME_FIELDS.items():
        minutes = getattr(fields, field)
        if minutes is not None:
            # The page shows the seconds when they are set, so drop the free-text time with them.
            data[f"{target}_seconds"] = minutes * 60 or None
            data[target] = None
    if fields.org_url is not None:
        data["org_url"] = fields.org_url or None
    for field, target in ORGANIZER_FIELDS.items():
        values = getattr(fields, field)
        if values is not None:
            data[target] = names.organizers(field, values)
    if fields.ingredients is not None:
        _apply_ingredients(data, fields.ingredients, repos, names)
    if fields.instructions is not None:
        _apply_instructions(data, fields.instructions)
    if fields.notes is not None:
        data["notes"] = [{"title": note.title, "text": note.text} for note in fields.notes]
    if fields.nutrition is not None:
        current = data.get("nutrition") or {}
        patch = Nutrition.model_validate(fields.nutrition).model_dump(by_alias=False, exclude_unset=True)
        data["nutrition"] = Nutrition.model_validate({**current, **patch}).model_dump(by_alias=False)
    if fields.settings is not None:
        data["settings"] = {**(data.get("settings") or {}), **fields.settings.model_dump(exclude_none=True)}


def _recipe_result(user: PrivateUser, recipe: Any) -> dict:
    return {
        "id": str(recipe.id),
        "slug": recipe.slug,
        "name": recipe.name,
        "url": _recipe_link(user, recipe.slug),
        "ingredients": [_ingredient_summary(row) for row in recipe.recipe_ingredient],
        "instructions": [
            {
                "id": str(step.id),
                "title": step.title,
                "text": step.text,
                "ingredientReferenceIds": [str(ref.reference_id) for ref in step.ingredient_references],
            }
            for step in recipe.recipe_instructions
        ],
        "tags": [tag.name for tag in recipe.tags],
        "categories": [category.name for category in recipe.recipe_category],
        "tools": [tool.name for tool in recipe.tools],
        "nutrition": recipe.nutrition.model_dump(by_alias=True) if recipe.nutrition else None,
    }


def _plan_edits(
    edits: list[tuple[RecipeOut, RecipeFields]], user: PrivateUser, repos: AllRepositories
) -> tuple[list[tuple[str, RecipeDraft]], dict[str, list[str]]]:
    """Check every edit without writing, then build the drafts, creating foods, units, and organizers by name."""
    for recipe, fields in edits:
        _apply_fields(recipe.model_dump(), fields, repos, _Names(user, repos, dry=True))
    names = _Names(user, repos, dry=False)
    drafts = []
    for recipe, fields in edits:
        data = recipe.model_dump()
        _apply_fields(data, fields, repos, names)
        drafts.append((recipe.slug, RecipeDraft.model_validate(data)))
    return drafts, names.created


RECIPE_FIELDS_HELP = (
    "Every field is optional: name, description, servings and yield, times in minutes, source URL, tags, "
    "categories, tools, the full ingredient list, the full list of steps with the ingredients each step uses, "
    "notes, nutrition, and settings. Foods, units, tags, categories, and tools are given by name; a name that "
    "matches nothing in the group is created."
)


@mcp.tool(
    description=(
        "Create one or more recipes in the connected household in one call, each with as much content as you have. "
        "Give `recipes` for full recipes, or `names` for empty recipes to fill in later with update_recipe. "
        + RECIPE_FIELDS_HELP
        + " The call creates every recipe or, if one is not valid, none."
    ),
    annotations=WRITE,
    meta=_tool_meta("create_recipes"),
)
def create_recipes(names: list[str] | None = None, recipes: list[NewRecipe] | None = None) -> dict:
    planned = [NewRecipe(name=name) for name in names or []] + list(recipes or [])
    return {"created": _create_recipes(planned)}


@mcp.tool(
    description=(
        "Create a recipe in the connected household, with its ingredients, steps, and other content. "
        + RECIPE_FIELDS_HELP
        + " To import a recipe from a web page, use import_recipe_from_url. To create several, use create_recipes."
    ),
    annotations=WRITE,
    meta=_tool_meta("create_recipe"),
)
def create_recipe(
    name: str,
    description: str | None = None,
    recipe_servings: float | None = None,
    recipe_yield_quantity: float | None = None,
    recipe_yield: str | None = None,
    total_time_minutes: int | None = None,
    prep_time_minutes: int | None = None,
    perform_time_minutes: int | None = None,
    org_url: str | None = None,
    tags: list[str] | None = None,
    categories: list[str] | None = None,
    tools: list[str] | None = None,
    ingredients: list[IngredientRow] | None = None,
    instructions: list[InstructionStep] | None = None,
    notes: list[RecipeNoteInput] | None = None,
    nutrition: NutritionPatch | None = None,
    settings: RecipeSettingsChange | None = None,
) -> dict:
    fields = {key: value for key, value in locals().items() if value is not None}
    return _create_recipes([NewRecipe.model_validate(fields)])[0]


def _create_recipes(recipes: list[NewRecipe]) -> list[dict]:
    _check_batch(recipes, "recipe")
    for recipe in recipes:
        _recipe_name(recipe.name)
    with _context("recipes:write") as (user, repos, household):
        service = RecipeService(repos, user, household, get_locale_provider("en-US"))
        # A blank recipe stands in for each new one so the whole call can be checked before anything is written.
        blank = RecipeOut.model_validate(
            {
                "id": uuid4(),
                "user_id": user.id,
                "household_id": user.household_id,
                "group_id": user.group_id,
                "name": "check",
                "slug": "check",
            }
        )
        for recipe in recipes:
            _apply_fields(blank.model_dump(), recipe, repos, _Names(user, repos, dry=True))
        created: list[RecipeOut] = []
        try:
            for recipe in recipes:
                new = service.create_one(RecipeCreate(name=_recipe_name(recipe.name)))
                created.append(new)
            edits: list[tuple[RecipeOut, RecipeFields]] = [
                (new, recipe.model_copy(update={"name": None})) for new, recipe in zip(created, recipes, strict=True)
            ]
            drafts, _ = _plan_edits(edits, user, repos)
            results = [service.update_one(slug, draft) for slug, draft in drafts]
        except Exception:
            for new in created:
                service.delete_one(new.slug)
            raise
        logger.info("MCP create_recipes by user %s (%d recipes)", user.id, len(results))
        return [_recipe_result(user, recipe) for recipe in results]


@mcp.tool(
    description=(
        "Change any part of one or more recipes the connected user may edit, in one call. "
        + RECIPE_FIELDS_HELP
        + " Leave a field out to keep its value. `ingredients` and `instructions` are the whole list: keep a row or "
        "step by giving its referenceId or id from get_recipe. The call checks all recipes before it changes any."
    ),
    annotations=UPDATE,
    meta=_tool_meta("update_recipes"),
)
def update_recipes(recipes: list[RecipeChange]) -> dict:
    return {"updated": _update_recipes(recipes)}


@mcp.tool(
    description=(
        "Change any part of a recipe the connected user may edit: name, description, servings, yield, times, source "
        "URL, tags, categories, tools, ingredients, steps, notes, nutrition, or settings. Leave a field out to keep "
        "its value. `ingredients` and `instructions` replace the whole list: read the recipe with get_recipe first "
        "and give each row's referenceId and each step's id to keep it. Rows and steps without one are added. "
        "Foods, units, tags, categories, and tools are given by name; a name that matches nothing in the group is "
        "created. To change several recipes, use update_recipes."
    ),
    annotations=UPDATE,
    meta=_tool_meta("update_recipe"),
)
def update_recipe(
    slug_or_id: str,
    name: str | None = None,
    description: str | None = None,
    recipe_servings: float | None = None,
    recipe_yield_quantity: float | None = None,
    recipe_yield: str | None = None,
    total_time_minutes: int | None = None,
    prep_time_minutes: int | None = None,
    perform_time_minutes: int | None = None,
    org_url: str | None = None,
    tags: list[str] | None = None,
    categories: list[str] | None = None,
    tools: list[str] | None = None,
    ingredients: list[IngredientRow] | None = None,
    instructions: list[InstructionStep] | None = None,
    notes: list[RecipeNoteInput] | None = None,
    nutrition: NutritionPatch | None = None,
    settings: RecipeSettingsChange | None = None,
) -> dict:
    fields = {key: value for key, value in locals().items() if value is not None}
    return _update_recipes([RecipeChange.model_validate(fields)])[0]


@mcp.tool(
    description=(
        "Update per-serving nutrition facts on a recipe. Only provided fields are updated; "
        "omit fields to leave existing values untouched. To change several recipes, use update_recipes."
    ),
    annotations=UPDATE,
    meta=_tool_meta("update_recipe_nutrition"),
)
def update_recipe_nutrition(
    slug_or_id: str,
    calories: str | int | float | None = None,
    protein_content: str | int | float | None = None,
    carbohydrate_content: str | int | float | None = None,
    fat_content: str | int | float | None = None,
    saturated_fat_content: str | int | float | None = None,
    unsaturated_fat_content: str | int | float | None = None,
    trans_fat_content: str | int | float | None = None,
    fiber_content: str | int | float | None = None,
    sugar_content: str | int | float | None = None,
    sodium_content: str | int | float | None = None,
    cholesterol_content: str | int | float | None = None,
) -> dict:
    patch: NutritionPatch = {}
    for key, val in {
        "calories": calories,
        "protein_content": protein_content,
        "carbohydrate_content": carbohydrate_content,
        "fat_content": fat_content,
        "saturated_fat_content": saturated_fat_content,
        "unsaturated_fat_content": unsaturated_fat_content,
        "trans_fat_content": trans_fat_content,
        "fiber_content": fiber_content,
        "sugar_content": sugar_content,
        "sodium_content": sodium_content,
        "cholesterol_content": cholesterol_content,
    }.items():
        if val is not None:
            patch[key] = str(val)
    if not patch:
        raise ValueError("Provide at least one nutrition field to update")
    return _update_recipes([RecipeChange(slug_or_id=slug_or_id, nutrition=patch)])[0]


def _update_recipes(changes: list[RecipeChange]) -> list[dict]:
    _check_batch(changes, "recipe")
    for change in changes:
        if not change.has_changes():
            raise ValueError(f"Provide at least one change for {change.slug_or_id}")
    with _context("recipes:write") as (user, repos, household):
        service = RecipeService(repos, user, household, get_locale_provider("en-US"))
        edits: list[tuple[RecipeOut, RecipeFields]] = []
        seen: set[UUID] = set()
        for change in changes:
            existing = service.get_one(change.slug_or_id)
            if not repos.recipes.get_one(existing.id, "id"):
                raise ValueError(f"Recipe not found in this household: {change.slug_or_id}")
            if existing.id in seen:
                raise ValueError(f"Each recipe may occur only once in one call: {change.slug_or_id}")
            seen.add(existing.id)
            edits.append((existing, change))
        if not service.can_update([recipe.slug for recipe, _ in edits]):
            raise PermissionError("You do not have permission to edit every recipe in this call")
        drafts, created = _plan_edits(edits, user, repos)
        updated = [service.update_one(slug, draft) for slug, draft in drafts]
        logger.info("MCP update_recipes by user %s (%d recipes)", user.id, len(updated))
        results = [_recipe_result(user, recipe) for recipe in updated]
        if created:
            for result in results:
                result["createdInGroup"] = created
        return results


@mcp.tool(
    description=(
        "Delete one or more recipes the connected user may delete, in one call. This cannot be undone. "
        "The call deletes every recipe or, if one is not found or not allowed, none."
    ),
    annotations=UPDATE,
    meta=_tool_meta("delete_recipes"),
)
def delete_recipes(slugs_or_ids: list[str]) -> dict:
    _check_batch(slugs_or_ids, "recipe")
    with _context("recipes:write") as (user, repos, household):
        service = RecipeService(repos, user, household, get_locale_provider("en-US"))
        slugs: list[str] = []
        for slug_or_id in slugs_or_ids:
            existing = service.get_one(slug_or_id)
            if not repos.recipes.get_one(existing.id, "id"):
                raise ValueError(f"Recipe not found in this household: {slug_or_id}")
            if existing.slug in slugs:
                raise ValueError(f"Each recipe may occur only once in one call: {slug_or_id}")
            slugs.append(existing.slug)
        deleted = service.delete_many(slugs)
        logger.info("MCP delete_recipes by user %s (%d recipes)", user.id, len(deleted))
        return {"deleted": [{"id": str(recipe.id), "slug": recipe.slug, "name": recipe.name} for recipe in deleted]}


@mcp.tool(
    description="Copy a recipe in the connected household, with all its content, under a new name.",
    annotations=WRITE,
    meta=_tool_meta("duplicate_recipe"),
)
def duplicate_recipe(slug_or_id: str, name: str | None = None) -> dict:
    with _context("recipes:write") as (user, repos, household):
        service = RecipeService(repos, user, household, get_locale_provider("en-US"))
        existing = service.get_one(slug_or_id)
        if not repos.recipes.get_one(existing.id, "id"):
            raise ValueError("Recipe not found in this household")
        copy = service.duplicate_one(existing.slug, RecipeDuplicate(name=_recipe_name(name) if name else None))
        logger.info("MCP duplicate_recipe by user %s", user.id)
        return {"id": str(copy.id), "slug": copy.slug, "name": copy.name, "url": _recipe_link(user, copy.slug)}


@mcp.tool(
    description=(
        "Import a recipe from a web page into the connected household, as Mealie's 'Import from URL' does. "
        "Returns the new recipe; read it with get_recipe and change it with update_recipe."
    ),
    annotations=WRITE,
    meta=_tool_meta("import_recipe_from_url"),
)
async def import_recipe_from_url(url: str, include_tags: bool = False, include_categories: bool = False) -> dict:
    with _context("recipes:write") as (user, repos, household):
        translator = get_locale_provider("en-US")
        try:
            draft, extras = await create_from_html(
                url, repos, translator, include_tags=include_tags, include_categories=include_categories
            )
        except HTTPException as e:
            raise ValueError(f"Mealie could not read a recipe from {url}") from e
        if extras:
            context = ScraperContext(repos)
            if include_tags:
                draft.tags = [TagDraft.model_validate(tag) for tag in extras.use_tags(context)]
            if include_categories:
                draft.recipe_category = [CategoryDraft.model_validate(item) for item in extras.use_categories(context)]
            draft.tools = [ToolDraft.model_validate(tool) for tool in extras.use_tools(context)]
        recipe = RecipeService(repos, user, household, translator).create_one(draft)
        logger.info("MCP import_recipe_from_url by user %s", user.id)
        return {"id": str(recipe.id), "slug": recipe.slug, "name": recipe.name, "url": _recipe_link(user, recipe.slug)}


@mcp.tool(
    description=(
        "Record when the connected household last made a recipe. Leave `made_at` out to use now; "
        "set `clear` to remove the date."
    ),
    annotations=UPDATE,
    meta=_tool_meta("set_recipe_last_made"),
)
def set_recipe_last_made(slug_or_id: str, made_at: datetime | None = None, clear: bool = False) -> dict:
    with _context("recipes:write") as (user, repos, household):
        service = RecipeService(repos, user, household, get_locale_provider("en-US"))
        existing = service.get_one(slug_or_id)
        timestamp = None if clear else (made_at or datetime.now(UTC))
        service.update_last_made(existing.id, timestamp)
        logger.info("MCP set_recipe_last_made by user %s", user.id)
        return {"slug": existing.slug, "lastMade": timestamp.isoformat() if timestamp else None}


@mcp.tool(
    description="Set the connected user's own star rating (0 to 5) or favorite mark on a recipe.",
    annotations=UPDATE,
    meta=_tool_meta("set_recipe_rating"),
)
def set_recipe_rating(slug_or_id: str, rating: float | None = None, is_favorite: bool | None = None) -> dict:
    if rating is None and is_favorite is None:
        raise ValueError("Provide a rating or is_favorite")
    if rating is not None and not 0 <= rating <= 5:
        raise ValueError("rating must be between 0 and 5")
    with _context("recipes:write") as (user, repos, household):
        recipe = RecipeService(repos, user, household, get_locale_provider("en-US")).get_one(slug_or_id)
        current = repos.user_ratings.get_by_user_and_recipe(user.id, recipe.id)
        if current is None:
            current = repos.user_ratings.create(
                UserRatingSave(user_id=user.id, recipe_id=recipe.id, rating=rating, is_favorite=bool(is_favorite))
            )
        else:
            if rating is not None:
                current.rating = rating
            if is_favorite is not None:
                current.is_favorite = is_favorite
            current = repos.user_ratings.update(current.id, current)
        logger.info("MCP set_recipe_rating by user %s", user.id)
        return {"slug": recipe.slug, "rating": current.rating, "isFavorite": current.is_favorite}


@mcp.tool(
    description=(
        "Parse ingredient lines such as '2 cups plain flour, sifted' into quantity, unit, food, and note, "
        "as Mealie's ingredient parser does. Foods and units that match the group's are returned with their IDs. "
        "Nothing is saved; pass the rows to update_recipe or create_recipe."
    ),
    annotations=READ,
    meta=_tool_meta("parse_ingredients"),
)
async def parse_ingredients(lines: list[str], parser: Literal["nlp", "brute"] = "nlp") -> dict:
    _check_batch(lines, "line")
    with _context("recipes:read") as (user, repos, _):
        ingredient_parser = get_parser(
            RegisteredParser(parser), user.group_id, repos.session, get_locale_provider("en-US")
        )
        parsed = await ingredient_parser.parse(lines)
        rows = []
        for line, item in zip(lines, parsed, strict=True):
            ingredient = item.ingredient
            rows.append(
                {
                    "input": line,
                    "quantity": ingredient.quantity,
                    "unit": ingredient.unit.name if ingredient.unit else None,
                    "unitId": str(unit_id) if (unit_id := getattr(ingredient.unit, "id", None)) else None,
                    "food": ingredient.food.name if ingredient.food else None,
                    "foodId": str(food_id) if (food_id := getattr(ingredient.food, "id", None)) else None,
                    "note": ingredient.note,
                    "confidence": item.confidence.average,
                }
            )
        return {"ingredients": rows}


@mcp.tool(
    description="List the recipes on the connected household's Want to Try Soon list.",
    annotations=READ,
    meta=_tool_meta("list_want_to_try"),
)
def list_want_to_try() -> dict:
    with _context("recipes:read") as (user, repos, _):
        queued = HouseholdService(user.group_id, user.household_id, repos).get_want_to_try()
        group_recipes = get_repositories(repos.session, group_id=user.group_id, household_id=None).recipes
        items = []
        for entry in queued:
            recipe = group_recipes.get_one(entry.recipe_id, "id")
            if recipe:
                items.append(
                    {
                        "id": str(recipe.id),
                        "slug": recipe.slug,
                        "name": recipe.name,
                        "url": _recipe_link(user, recipe.slug),
                    }
                )
        return {"items": items}


@mcp.tool(
    description=(
        "Add one or more recipes to the connected household's Want to Try Soon list, or take them off it "
        "with want_to_try false."
    ),
    annotations=UPDATE,
    meta=_tool_meta("set_recipes_want_to_try"),
)
def set_recipes_want_to_try(slugs_or_ids: list[str], want_to_try: bool = True) -> dict:
    _check_batch(slugs_or_ids, "recipe")
    with _context("recipes:write") as (user, repos, household):
        recipes = RecipeService(repos, user, household, get_locale_provider("en-US"))
        found = [recipes.get_one(slug_or_id) for slug_or_id in slugs_or_ids]
        service = HouseholdService(user.group_id, user.household_id, repos)
        for recipe in found:
            service.set_want_to_try(recipe.id, want_to_try)
        logger.info("MCP set_recipes_want_to_try by user %s (%d recipes)", user.id, len(found))
        return {"updated": [{"slug": recipe.slug, "wantToTry": want_to_try} for recipe in found]}


@mcp.tool(
    description=(
        "List the group's recipe tags, categories, or tools, optionally filtered by a name fragment. "
        "update_recipe takes these by name."
    ),
    annotations=READ,
    meta=_tool_meta("list_recipe_organizers"),
)
def list_recipe_organizers(kind: Literal["tags", "categories", "tools"], search: str = "") -> dict:
    with _context("recipes:read") as (_, repos, __):
        repo = _organizer_repos(repos)[kind]
        items = repo.page_all(PaginationQuery(page=1, per_page=-1, order_by="name")).items
        term = _normalize(search)
        return {
            "items": [
                {"id": str(item.id), "name": item.name, "slug": item.slug}
                for item in items
                if not term or term in _normalize(item.name)
            ]
        }


def _editable_recipes(slugs_or_ids: list[str]) -> list[tuple[str, UUID]]:
    with _context("recipes:write") as (user, repos, household):
        service = RecipeService(repos, user, household, get_locale_provider("en-US"))
        found: list[tuple[str, UUID]] = []
        for slug_or_id in slugs_or_ids:
            existing = service.get_one(slug_or_id)
            if not repos.recipes.get_one(existing.id, "id"):
                raise ValueError(f"Recipe not found in this household: {slug_or_id}")
            found.append((existing.slug, existing.id))
        if len({recipe_id for _, recipe_id in found}) != len(found):
            raise ValueError("Each recipe may occur only once in one call")
        if not service.can_update([slug for slug, _ in found]):
            raise PermissionError("You do not have permission to edit every recipe in this call")
        return found


@mcp.tool(
    description=(
        "Create one-time URLs that set the images of one or more recipes from file uploads, where the connected "
        "user may edit the recipes. Use this for local image files so that the image data does not pass through "
        "the conversation: run each returned command, for example `curl --fail -T /path/to/photo.jpg '<upload_url>'`. "
        "Each URL expires after 10 minutes and accepts one image of at most 20 MB "
        "(JPEG, PNG, WebP, HEIC, AVIF, GIF, BMP, or TIFF)."
    ),
    annotations=WRITE,
    meta=_tool_meta("create_recipe_image_uploads"),
)
def create_recipe_image_uploads(slugs_or_ids: list[str]) -> dict:
    return {"uploads": _create_image_uploads(slugs_or_ids)}


@mcp.tool(
    description=(
        "Create a one-time URL that sets a recipe's image from a file upload, where the connected user may edit "
        "the recipe. Use this for a local image file so that the image data does not pass through the conversation: "
        "run the returned command, for example `curl --fail -T /path/to/photo.jpg '<upload_url>'`. "
        "The URL expires after 10 minutes and accepts one image of at most 20 MB "
        "(JPEG, PNG, WebP, HEIC, AVIF, GIF, BMP, or TIFF). For several recipes, use create_recipe_image_uploads."
    ),
    annotations=WRITE,
    meta=_tool_meta("create_recipe_image_upload"),
)
def create_recipe_image_upload(slug_or_id: str) -> dict:
    return _create_image_uploads([slug_or_id])[0]


def _create_image_uploads(slugs_or_ids: list[str]) -> list[dict]:
    from mealie.mcp.oauth import public_base_url
    from mealie.mcp.uploads import MAX_IMAGE_BYTES, UPLOAD_PATH, UPLOAD_TTL_SECONDS, create_upload_token

    _check_batch(slugs_or_ids, "recipe")
    recipes = _editable_recipes(slugs_or_ids)
    token = get_access_token()
    claims = (token.claims if token else None) or {}
    uploads = []
    with _context("recipes:write") as (user, _, __):
        provider = AskAiProvider(claims["ask_ai_provider"]) if "ask_ai_provider" in claims else None
        for slug, recipe_id in recipes:
            upload_token = create_upload_token(recipe_id, user, claims.get("grant_id"), provider)
            upload_url = f"{public_base_url()}{UPLOAD_PATH}/{upload_token}"
            uploads.append(
                {
                    "slug": slug,
                    "upload_url": upload_url,
                    "method": "PUT",
                    "command": f"curl --fail -T <path-to-image> '{upload_url}'",
                    "expires_in_seconds": UPLOAD_TTL_SECONDS,
                    "max_bytes": MAX_IMAGE_BYTES,
                }
            )
    logger.info("MCP create_recipe_image_uploads by user %s (%d recipes)", user.id, len(uploads))
    return uploads


@mcp.tool(
    description=(
        f"Set the images of up to {MAX_IMAGE_BATCH} recipes from public image URLs that Mealie downloads, where the "
        "connected user may edit the recipes. The call checks all recipes before it downloads any. "
        "Each download then succeeds or fails on its own: the result lists the images set and the errors."
    ),
    annotations=UPDATE,
    meta=_tool_meta("set_recipe_images_from_urls"),
)
async def set_recipe_images_from_urls(images: list[RecipeImageUrl]) -> dict:
    if len(images) > MAX_IMAGE_BATCH:
        raise ValueError(f"Provide at most {MAX_IMAGE_BATCH} images in one call")
    return await _set_recipe_images(images)


@mcp.tool(
    description=(
        "Set a recipe's image from a public image URL that Mealie downloads, "
        "where the connected user may edit the recipe. For several recipes, use set_recipe_images_from_urls."
    ),
    annotations=UPDATE,
    meta=_tool_meta("set_recipe_image_from_url"),
)
async def set_recipe_image_from_url(slug_or_id: str, image_url: str) -> dict:
    result = await _set_recipe_images([RecipeImageUrl(slug_or_id=slug_or_id, image_url=image_url)])
    if result["errors"]:
        raise ValueError(result["errors"][0]["error"])
    return result["updated"][0]


async def _download_image(recipe_id: UUID, image_url: str) -> None:
    try:
        image_path = await RecipeDataService(recipe_id).scrape_image(image_url)
    except NotAnImageError as e:
        raise ValueError("The URL is not an image") from e
    except InvalidDomainError as e:
        raise ValueError("The URL is not from an allowed domain") from e
    except UnidentifiedImageError as e:
        raise ValueError("The URL is not a supported image") from e
    if image_path is None:
        raise ValueError("The image could not be downloaded")


async def _set_recipe_images(images: list[RecipeImageUrl]) -> dict:
    _check_batch(images, "image")
    if any(not image.image_url.strip() for image in images):
        raise ValueError("Provide an image URL for each recipe")
    # The downloads run outside a database session, after the permission checks.
    recipes = _editable_recipes([image.slug_or_id for image in images])
    limit = asyncio.Semaphore(IMAGE_DOWNLOADS)

    async def download(recipe_id: UUID, image_url: str) -> str | None:
        async with limit:
            try:
                await _download_image(recipe_id, image_url.strip())
            except ValueError as e:
                return str(e)
            return None

    failures = await asyncio.gather(
        *(download(recipe_id, image.image_url) for (_, recipe_id), image in zip(recipes, images, strict=True))
    )
    updated, errors = [], []
    with _context("recipes:write") as (user, repos, _):
        for (slug, _), image, error in zip(recipes, images, failures, strict=True):
            if error:
                errors.append({"slug": slug, "image_url": image.image_url, "error": error})
            else:
                updated.append(
                    {"slug": slug, "image": repos.recipes.update_image(slug), "url": _recipe_link(user, slug)}
                )
    logger.info("MCP set_recipe_images_from_urls by user %s (%d set, %d failed)", user.id, len(updated), len(errors))
    return {"updated": updated, "errors": errors}


MAX_BATCH = 100
MAX_SEARCH_TERMS = 50
MATCHES_PER_TERM = 5


def _uuid(value: str, field: str) -> UUID:
    try:
        return UUID(value)
    except (AttributeError, TypeError, ValueError) as e:
        raise ValueError(f"{field} is not a valid ID: {value}") from e


def _check_batch(items: list, noun: str) -> None:
    if not items:
        raise ValueError(f"Provide at least one {noun}")
    if len(items) > MAX_BATCH:
        raise ValueError(f"Provide at most {MAX_BATCH} {noun}s in one call")


def _unique_ids(values: list[str], field: str) -> list[UUID]:
    ids = [_uuid(value, field) for value in values]
    if len(set(ids)) != len(ids):
        raise ValueError(f"Each {field} may occur only once in one call")
    return ids


def _food(repos: AllRepositories, food_id: str) -> IngredientFoodOut:
    food = repos.ingredient_foods.get_one(_uuid(food_id, "food_id"))
    if not food:
        raise ValueError(f"Food not found: {food_id}")
    return food


def _unit(repos: AllRepositories, unit_id: str) -> IngredientUnitOut:
    unit = repos.ingredient_units.get_one(_uuid(unit_id, "unit_id"))
    if not unit:
        raise ValueError(f"Unit not found: {unit_id}")
    return unit


def _organizer_repos(repos: AllRepositories) -> dict[str, RepositoryGeneric[Any, Any]]:
    return {"tags": repos.tags, "categories": repos.categories, "tools": repos.tools}


def _normalize(value: str | None) -> str:
    return " ".join((value or "").casefold().split())


def _food_summary(food: IngredientFoodOut) -> dict:
    return {
        "id": str(food.id),
        "name": food.name,
        "pluralName": food.plural_name,
        "aliases": [alias.name for alias in food.aliases],
        "label": food.label.name if food.label else None,
    }


def _unit_summary(unit: IngredientUnitOut) -> dict:
    return {
        "id": str(unit.id),
        "name": unit.name,
        "pluralName": unit.plural_name,
        "abbreviation": unit.abbreviation,
        "pluralAbbreviation": unit.plural_abbreviation,
        "aliases": [alias.name for alias in unit.aliases],
    }


def _food_names(food: IngredientFoodOut) -> list[str]:
    return [food.name, food.plural_name or "", *(alias.name for alias in food.aliases)]


def _unit_names(unit: IngredientUnitOut) -> list[str]:
    return [
        unit.name,
        unit.plural_name or "",
        unit.abbreviation,
        unit.plural_abbreviation or "",
        *(alias.name for alias in unit.aliases),
    ]


def _match_rank(term: str, names: list[str]) -> int | None:
    """0 for an exact match on any name, 1 when a name contains the term or the term contains a name."""
    normalized = [name for name in (_normalize(name) for name in names) if name]
    if term in normalized:
        return 0
    if any(term in name or (len(name) > 2 and f" {name} " in f" {term} ") for name in normalized):
        return 1
    return None


def _lookup(terms: list[str], records: list, names, summary) -> dict:
    if len(terms) > MAX_SEARCH_TERMS:
        raise ValueError(f"Provide at most {MAX_SEARCH_TERMS} search terms in one call")
    results = []
    for term in terms:
        normalized = _normalize(term)
        ranked = []
        if normalized:
            for record in records:
                rank = _match_rank(normalized, names(record))
                if rank is not None:
                    ranked.append((rank, _normalize(record.name), record))
        ranked.sort(key=lambda match: (match[0], match[1]))
        results.append(
            {
                "search": term,
                "matches": [{**summary(record), "exact": rank == 0} for rank, _, record in ranked[:MATCHES_PER_TERM]],
            }
        )
    return {"results": results}


@mcp.tool(
    description=(
        "List the foods in the connected group, with their IDs, names, plural names, and aliases. "
        "Give `search` a list of names, e.g. every ingredient of a recipe, to look them all up in one call: "
        "each name returns its best matches, with `exact` true when a name, plural name, or alias matches. "
        "Leave `search` empty to page through all foods."
    ),
    annotations=READ,
    meta=_tool_meta("list_foods"),
)
def list_foods(search: list[str] | None = None, page: int = 1, per_page: int = 50) -> dict:
    with _context("recipes:read") as (_, repos, __):
        if search:
            foods = repos.ingredient_foods.page_all(PaginationQuery(page=1, per_page=-1, order_by="name")).items
            return _lookup(search, foods, _food_names, _food_summary)
        q = _page(page, per_page)
        q.order_by = "name"
        found = repos.ingredient_foods.page_all(q)
        return {"page": found.page, "total": found.total, "items": [_food_summary(food) for food in found.items]}


@mcp.tool(
    description=(
        "List the units in the connected group, with their IDs, names, abbreviations, and aliases. "
        "Give `search` a list of units as they appear in recipes, e.g. ['tbsp', 'cups', 'g'], to look them all up "
        "in one call: each returns its best matches, with `exact` true when a name, abbreviation, or alias matches. "
        "Leave `search` empty to page through all units."
    ),
    annotations=READ,
    meta=_tool_meta("list_units"),
)
def list_units(search: list[str] | None = None, page: int = 1, per_page: int = 50) -> dict:
    with _context("recipes:read") as (_, repos, __):
        if search:
            units = repos.ingredient_units.page_all(PaginationQuery(page=1, per_page=-1, order_by="name")).items
            return _lookup(search, units, _unit_names, _unit_summary)
        q = _page(page, per_page)
        q.order_by = "name"
        found = repos.ingredient_units.page_all(q)
        return {"page": found.page, "total": found.total, "items": [_unit_summary(unit) for unit in found.items]}


class IngredientChange(BaseModel):
    model_config = ConfigDict(extra="forbid")

    reference_id: str = Field(description="The ingredient row's referenceId from get_recipe.")
    quantity: float | None = Field(None, ge=0, description="The amount. Use 0 for no amount.")
    unit_id: str | None = Field(None, description="A unit ID from list_units. An empty string removes the unit.")
    food_id: str | None = Field(None, description="A food ID from list_foods. An empty string removes the food.")
    note: str | None = Field(None, description="Text after the food, e.g. 'finely chopped'. An empty string clears it.")


def _ingredient_text(row: dict) -> str | None:
    # An unparsed row keeps its whole text in the note. The display of such a row can show the
    # quantity twice, so use the note, as the recipe parser in the UI does.
    if not row.get("food") and not row.get("unit"):
        return row.get("note") or row.get("display") or None
    return row.get("display") or None


def _ingredient_summary(row: RecipeIngredient) -> dict:
    return {
        "referenceId": str(row.reference_id),
        "display": row.display,
        "originalText": row.original_text,
        "quantity": row.quantity,
        "unit": row.unit.name if row.unit else None,
        "food": row.food.name if row.food else None,
        "note": row.note,
    }


@mcp.tool(
    description=(
        "Set the quantity, unit, food, and note of ingredient rows on a recipe, where the connected user may edit it. "
        "Identify each row by the referenceId that get_recipe returns. Leave a field out to keep its value. "
        "Look up food and unit IDs with list_foods and list_units. The rows keep their position, section title, "
        "and links to cooking steps. A row without original text keeps its text from before the change as "
        "its original text. The call changes all rows or, if one row is not valid, none."
    ),
    annotations=UPDATE,
    meta=_tool_meta("update_recipe_ingredients"),
)
def update_recipe_ingredients(slug_or_id: str, ingredients: list[IngredientChange]) -> dict:
    _check_batch(ingredients, "ingredient")
    reference_ids = _unique_ids([change.reference_id for change in ingredients], "reference_id")
    with _context("recipes:write") as (user, repos, household):
        service = RecipeService(repos, user, household, get_locale_provider("en-US"))
        existing = service.get_one(slug_or_id)
        if not repos.recipes.get_one(existing.id, "id"):
            raise ValueError("Recipe not found in this household")
        if not service.can_update([existing.slug]):
            raise PermissionError("You do not have permission to edit this recipe")

        data = existing.model_dump()
        rows = {UUID(str(row["reference_id"])): row for row in data["recipe_ingredient"]}
        for reference_id, change in zip(reference_ids, ingredients, strict=True):
            row = rows.get(reference_id)
            if row is None:
                raise ValueError(f"Ingredient not found on this recipe: {change.reference_id}")
            if change.quantity is None and change.unit_id is None and change.food_id is None and change.note is None:
                raise ValueError(f"Provide a change for ingredient {change.reference_id}")
            if not row.get("original_text"):
                row["original_text"] = _ingredient_text(row)
            if change.quantity is not None:
                row["quantity"] = change.quantity
            if change.unit_id is not None:
                row["unit"] = _unit(repos, change.unit_id).model_dump() if change.unit_id else None
            if change.food_id is not None:
                row["food"] = _food(repos, change.food_id).model_dump() if change.food_id else None
            if change.note is not None:
                row["note"] = change.note
            row["display"] = ""

        updated = service.update_one(existing.slug, RecipeDraft.model_validate(data))
        logger.info("MCP update_recipe_ingredients by user %s", user.id)
        changed = set(reference_ids)
        return {
            "slug": updated.slug,
            "ingredients": [
                _ingredient_summary(row) for row in updated.recipe_ingredient if row.reference_id in changed
            ],
        }


@mcp.tool(
    description="List meal plan entries for the connected household.",
    annotations=READ,
    meta=_tool_meta("list_meal_plan"),
)
def list_meal_plan(
    page: int = 1, per_page: int = 25, start_date: date | None = None, end_date: date | None = None
) -> dict:
    with _context("mealplans:read") as (_, repos, __):
        q = _page(page, per_page)
        filters = []
        if start_date:
            filters.append(f"date >= {start_date.isoformat()}")
        if end_date:
            filters.append(f"date <= {end_date.isoformat()}")
        if filters:
            q.query_filter = " AND ".join(filters)
        found = repos.meals.page_all(q)
        return {"page": found.page, "total": found.total, "items": [_summary(item) for item in found.items]}


class MealPlanEntryAdd(BaseModel):
    model_config = ConfigDict(extra="forbid")

    date: Date
    title: str = Field("", description="A note or a meal without a recipe. Optional when recipe_id is set.")
    recipe_id: str | None = Field(None, description="A recipe ID from search_recipes.")
    entry_type: PlanEntryType = PlanEntryType.dinner


class MealPlanEntryChange(BaseModel):
    model_config = ConfigDict(extra="forbid")

    entry_id: int
    date: Date | None = None
    title: str | None = None
    recipe_id: str | None = Field(None, description="A recipe ID from search_recipes. An empty string removes it.")
    entry_type: PlanEntryType | None = None


def _meal_summary(item: Any) -> dict:
    return {
        "id": item.id,
        "date": item.date.isoformat(),
        "entryType": item.entry_type.value,
        "title": item.title,
        "recipeId": str(item.recipe_id) if item.recipe_id else None,
        "recipeName": item.recipe.name if getattr(item, "recipe", None) else None,
    }


def _recipe_id(repos: AllRepositories, recipe_id: str) -> UUID:
    recipe_uuid = _uuid(recipe_id, "recipe_id")
    if not repos.recipes.get_one(recipe_uuid, "id"):
        raise ValueError(f"Recipe not found in this household: {recipe_id}")
    return recipe_uuid


@mcp.tool(
    description=(
        "Add one or more meal plan entries for the connected household in one call, "
        "e.g. a whole week of dinners. The call adds all entries or, if one entry is not valid, none."
    ),
    annotations=WRITE,
    meta=_tool_meta("add_meal_plan_entries"),
)
def add_meal_plan_entries(entries: list[MealPlanEntryAdd]) -> dict:
    _check_batch(entries, "entry")
    with _context("mealplans:write") as (user, repos, _):
        created = repos.meals.create_many([_meal_entry_save(entry, user, repos) for entry in entries])
        logger.info("MCP add_meal_plan_entries by user %s (%d entries)", user.id, len(created))
        return {"created": [_meal_summary(item) for item in created]}


@mcp.tool(
    description="Add a meal plan entry for the connected household.",
    annotations=WRITE,
    meta=_tool_meta("add_meal_plan_entry"),
)
def add_meal_plan_entry(
    date: Date, title: str = "", recipe_id: str | None = None, entry_type: PlanEntryType = PlanEntryType.dinner
) -> dict:
    entry = MealPlanEntryAdd(date=date, title=title, recipe_id=recipe_id, entry_type=entry_type)
    with _context("mealplans:write") as (user, repos, _):
        created = repos.meals.create(_meal_entry_save(entry, user, repos))
        logger.info("MCP add_meal_plan_entry by user %s", user.id)
        return _summary(created)


def _meal_entry_save(entry: MealPlanEntryAdd, user: PrivateUser, repos: AllRepositories) -> PlanEntrySave:
    if not entry.title.strip() and not entry.recipe_id:
        raise ValueError("Each entry needs a title or a recipe_id")
    return PlanEntrySave(
        date=entry.date,
        title=entry.title.strip(),
        recipe_id=_recipe_id(repos, entry.recipe_id) if entry.recipe_id else None,
        entry_type=entry.entry_type,
        group_id=user.group_id,
        user_id=user.id,
    )


@mcp.tool(
    description=(
        "Change the date, title, recipe, or meal type of one or more household meal plan entries in one call. "
        "Leave a field out to keep its value. The call checks all entries before it changes any."
    ),
    annotations=UPDATE,
    meta=_tool_meta("update_meal_plan_entries"),
)
def update_meal_plan_entries(entries: list[MealPlanEntryChange]) -> dict:
    return {"updated": [_meal_summary(item) for item in _update_meal_plan_entries(entries)]}


@mcp.tool(
    description="Change the title, date, or meal type of a household meal plan entry.",
    annotations=UPDATE,
    meta=_tool_meta("update_meal_plan_entry"),
)
def update_meal_plan_entry(
    entry_id: int, date: Date | None = None, title: str | None = None, entry_type: PlanEntryType | None = None
) -> dict:
    entry = MealPlanEntryChange(entry_id=entry_id, date=date, title=title, entry_type=entry_type)
    return _summary(_update_meal_plan_entries([entry])[0])


def _update_meal_plan_entries(entries: list[MealPlanEntryChange]) -> list[PlanEntryOut]:
    _check_batch(entries, "entry")
    if len({entry.entry_id for entry in entries}) != len(entries):
        raise ValueError("Each entry_id may occur only once in one call")
    with _context("mealplans:write") as (user, repos, __):
        planned: list[tuple[int, dict[str, object]]] = []
        for entry in entries:
            if not repos.meals.get_one(entry.entry_id):
                raise ValueError(f"Meal plan entry not found: {entry.entry_id}")
            changes: dict[str, object] = {}
            if entry.date is not None:
                changes["date"] = entry.date
            if entry.title is not None:
                changes["title"] = entry.title
            if entry.recipe_id is not None:
                changes["recipe_id"] = _recipe_id(repos, entry.recipe_id) if entry.recipe_id else None
            if entry.entry_type is not None:
                changes["entry_type"] = entry.entry_type
            if not changes:
                raise ValueError(f"Provide a change for entry {entry.entry_id}")
            planned.append((entry.entry_id, changes))
        updated = [repos.meals.patch(entry_id, changes) for entry_id, changes in planned]
        logger.info("MCP update_meal_plan_entries by user %s (%d entries)", user.id, len(updated))
        return updated


@mcp.tool(
    description=(
        "Remove one or more entries from the connected household's meal plan in one call. "
        "The call removes every entry or, if one is not found, none."
    ),
    annotations=UPDATE,
    meta=_tool_meta("delete_meal_plan_entries"),
)
def delete_meal_plan_entries(entry_ids: list[int]) -> dict:
    _check_batch(entry_ids, "entry")
    if len(set(entry_ids)) != len(entry_ids):
        raise ValueError("Each entry_id may occur only once in one call")
    with _context("mealplans:write") as (user, repos, __):
        for entry_id in entry_ids:
            if not repos.meals.get_one(entry_id):
                raise ValueError(f"Meal plan entry not found: {entry_id}")
        deleted = [repos.meals.delete(entry_id) for entry_id in entry_ids]
        logger.info("MCP delete_meal_plan_entries by user %s (%d entries)", user.id, len(deleted))
        return {"deleted": [_meal_summary(item) for item in deleted]}


@mcp.tool(
    description=(
        "Mark a meal plan entry as cooked, or not cooked, as the meal plan page does. Marking it cooked takes its "
        "recipe off the household's Want to Try Soon list, and a note is saved to the recipe's timeline."
    ),
    annotations=UPDATE,
    meta=_tool_meta("set_meal_plan_entry_cooked"),
)
def set_meal_plan_entry_cooked(entry_id: int, cooked: bool = True, note: str = "") -> dict:
    with _context("mealplans:write") as (user, repos, __):
        existing = repos.meals.get_one(entry_id)
        if not existing:
            raise ValueError(f"Meal plan entry not found: {entry_id}")
        timeline_event_id = existing.timeline_event_id
        if cooked and existing.recipe_id:
            HouseholdService(user.group_id, user.household_id, repos).set_want_to_try(existing.recipe_id, False)
            if note.strip():
                event = repos.recipe_timeline_events.create(
                    RecipeTimelineEventCreate(
                        recipe_id=existing.recipe_id,
                        user_id=user.id,
                        subject=f"Cooked {existing.recipe.name if existing.recipe else existing.title}",
                        message=note.strip(),
                        event_type=TimelineEventType.info,
                    )
                )
                timeline_event_id = event.id
        updated = repos.meals.patch(entry_id, {"cooked": cooked, "timeline_event_id": timeline_event_id})
        logger.info("MCP set_meal_plan_entry_cooked by user %s", user.id)
        return {**_meal_summary(updated), "cooked": updated.cooked}


@mcp.tool(
    description=(
        "List packages and batches in the connected household's freezers, including their named locations, "
        "amounts, and any planned cook and pull dates. Optionally filter by name or an exact location."
    ),
    annotations=READ,
    meta=_tool_meta("list_freezer_items"),
)
def list_freezer_items(search: str = "", location: str = "") -> dict[str, list[FreezerItemOut]]:
    with _context("freezer:read") as (user, repos, _):
        items = FreezerService(repos, user.group_id, user.household_id).list_items()
        return {
            "items": [
                item
                for item in items
                if search.strip().casefold() in item.name.casefold()
                and (not location.strip() or location.strip().casefold() == item.location.casefold())
            ]
        }


@mcp.tool(
    description=(
        "Find freezer items that match the structured ingredients of a dated meal plan entry. "
        "Use the available packages, locations and recipe quantities to offer a choice between using the freezer "
        "and buying fresh. Use schedule_freezer_item to plan a pull or add_shopping_items to buy fresh."
    ),
    annotations=READ,
    meta=_tool_meta("get_freezer_meal_options"),
)
def get_freezer_meal_options(meal_plan_id: int) -> dict[str, list[FreezerMealIngredientOut]]:
    with _context("freezer:read") as (user, repos, _):
        return {"ingredients": FreezerService(repos, user.group_id, user.household_id).meal_options(meal_plan_id)}


class FreezerItemReplace(BaseModel):
    model_config = ConfigDict(extra="forbid")

    item_id: UUID = Field(description="A freezer item ID from list_freezer_items.")
    item: FreezerItemCreate


class FreezerItemSchedule(BaseModel):
    model_config = ConfigDict(extra="forbid")

    item_id: UUID = Field(description="A freezer item ID from list_freezer_items.")
    plan: FreezerScheduleUpdate


def _freezer(user: PrivateUser, repos: AllRepositories) -> FreezerService:
    return FreezerService(repos, user.group_id, user.household_id)


@mcp.tool(
    description=(
        "Add one or more packages or batches to named freezer locations in the connected household in one call, "
        "e.g. a whole freezer restock. Use food_id if known to match recipe ingredients, and use amount for the "
        "package weight or size. The call adds all items or, if one item is not valid, none."
    ),
    annotations=WRITE,
    meta=_tool_meta("add_freezer_items"),
)
def add_freezer_items(items: list[FreezerItemCreate]) -> dict[str, list[FreezerItemOut]]:
    _check_batch(items, "item")
    with _context("freezer:write") as (user, repos, _):
        created = _freezer(user, repos).add_items(items)
        logger.info("MCP add_freezer_items by user %s (%d items)", user.id, len(created))
        return {"created": created}


@mcp.tool(
    description=(
        "Add one package or batch to a named freezer location in the connected household. "
        "Use food_id if known to match recipe ingredients, and use amount for the package weight or size. "
        "To add several, use add_freezer_items."
    ),
    annotations=WRITE,
    meta=_tool_meta("add_freezer_item"),
)
def add_freezer_item(item: FreezerItemCreate) -> FreezerItemOut:
    with _context("freezer:write") as (user, repos, _):
        return _freezer(user, repos).add_item(item)


@mcp.tool(
    description=(
        "Replace the inventory details, including the named location, of one or more freezer packages in one call, "
        "e.g. moving several packages to another freezer. The call checks all items before it changes any."
    ),
    annotations=UPDATE,
    meta=_tool_meta("update_freezer_items"),
)
def update_freezer_items(items: list[FreezerItemReplace]) -> dict[str, list[FreezerItemOut]]:
    _check_batch(items, "item")
    with _context("freezer:write") as (user, repos, _):
        updated = _freezer(user, repos).update_items([(change.item_id, change.item) for change in items])
        logger.info("MCP update_freezer_items by user %s (%d items)", user.id, len(updated))
        return {"updated": updated}


@mcp.tool(
    description=(
        "Replace the inventory details of a freezer package, including its named location. "
        "To change several, use update_freezer_items."
    ),
    annotations=UPDATE,
    meta=_tool_meta("update_freezer_item"),
)
def update_freezer_item(item_id: UUID, item: FreezerItemCreate) -> FreezerItemOut:
    with _context("freezer:write") as (user, repos, _):
        return _freezer(user, repos).update_item(item_id, item)


FREEZER_SCHEDULE_HELP = (
    "Pass either a cook date or the ID of a dated meal plan entry, "
    "and the number of days to thaw in the refrigerator. Use a meal plan ID so the pull follows meal changes. "
    "Allow about one day for steak, a small pack of chicken breasts or ground meat, two or more for whole "
    "chicken or large cuts, and overnight for seafood that needs thawing. Size and fridge temperature matter. "
    "Use zero when the package or recipe directs cooking from frozen. Pass an empty plan to clear the schedule."
)


@mcp.tool(
    description=(
        "Plan when to pull one or more freezer packages in one call, e.g. every package for the week's meals. "
        + FREEZER_SCHEDULE_HELP
        + " The call checks all items and meals before it schedules any."
    ),
    annotations=UPDATE,
    meta=_tool_meta("schedule_freezer_items"),
)
def schedule_freezer_items(items: list[FreezerItemSchedule]) -> dict[str, list[FreezerItemOut]]:
    _check_batch(items, "item")
    with _context("freezer:write") as (user, repos, _):
        scheduled = _freezer(user, repos).schedule_items([(change.item_id, change.plan) for change in items])
        logger.info("MCP schedule_freezer_items by user %s (%d items)", user.id, len(scheduled))
        return {"updated": scheduled}


@mcp.tool(
    description="Plan when to pull a freezer package. "
    + FREEZER_SCHEDULE_HELP
    + " To plan several, use schedule_freezer_items.",
    annotations=UPDATE,
    meta=_tool_meta("schedule_freezer_item"),
)
def schedule_freezer_item(item_id: UUID, plan: FreezerScheduleUpdate) -> FreezerItemOut:
    with _context("freezer:write") as (user, repos, _):
        return _freezer(user, repos).schedule(item_id, plan)


@mcp.tool(
    description=(
        "Remove one or more packages from inventory and clear their planned pulls after they have physically left "
        "the freezer. The call removes all items or, if one is not in the household, none."
    ),
    annotations=UPDATE,
    meta=_tool_meta("take_out_freezer_items"),
)
def take_out_freezer_items(item_ids: list[UUID]) -> dict[str, list[FreezerItemOut]]:
    _check_batch(item_ids, "item")
    with _context("freezer:write") as (user, repos, _):
        removed = _freezer(user, repos).take_out_items(item_ids)
        logger.info("MCP take_out_freezer_items by user %s (%d items)", user.id, len(removed))
        return {"removed": removed}


@mcp.tool(
    description=(
        "Remove a package from inventory and clear its planned pull after it has physically left the freezer. "
        "To remove several, use take_out_freezer_items."
    ),
    annotations=UPDATE,
    meta=_tool_meta("take_out_freezer_item"),
)
def take_out_freezer_item(item_id: UUID) -> FreezerItemOut:
    with _context("freezer:write") as (user, repos, _):
        return _freezer(user, repos).take_out(item_id)


@mcp.tool(
    description="List pantry foods and their stock status in the connected household. Filter by name or stock status.",
    annotations=READ,
    meta=_tool_meta("list_pantry_items"),
)
def list_pantry_items(search: str = "", status: Literal["in_stock", "low"] | None = None) -> dict:
    with _context("pantry:read") as (user, repos, _):
        return {
            "items": [
                {"foodId": str(food_id), "name": name, "status": stock_status}
                for food_id, name, stock_status in repos.ingredient_foods.list_pantry_stock(user.household_id)
                if (status is None or status == stock_status) and search.strip().casefold() in name.casefold()
            ]
        }


PantryStockStatus = Literal["in_stock", "low", "out"]


class PantryStockChange(BaseModel):
    model_config = ConfigDict(extra="forbid")

    food_id: str = Field(description="A food ID from list_pantry_items or list_foods.")
    status: PantryStockStatus


@mcp.tool(
    description=(
        "Set one or more foods to in_stock, low, or out in the connected household's pantry in one call, "
        "e.g. a whole grocery haul or a pantry check. Use list_pantry_items or list_foods to find food IDs. "
        "Setting out removes a food from the pantry; it remains available in the recipe food catalog. "
        "The call changes all foods or, if one food is not valid, none."
    ),
    annotations=UPDATE,
    meta=_tool_meta("set_pantry_stock_statuses"),
)
def set_pantry_stock_statuses(items: list[PantryStockChange]) -> dict:
    return {"updated": _set_pantry_stock_statuses(items)}


@mcp.tool(
    description=(
        "Set a food to in_stock, low, or out in the connected household's pantry. "
        "Use list_pantry_items or list_foods to find its food ID. "
        "Setting out removes the food from the pantry. It remains available in the recipe food catalog. "
        "To change several foods, use set_pantry_stock_statuses."
    ),
    annotations=UPDATE,
    meta=_tool_meta("set_pantry_stock_status"),
)
def set_pantry_stock_status(food_id: UUID, status: PantryStockStatus) -> dict:
    return _set_pantry_stock_statuses([PantryStockChange(food_id=str(food_id), status=status)])[0]


def _set_pantry_stock_statuses(items: list[PantryStockChange]) -> list[dict]:
    _check_batch(items, "item")
    food_ids = _unique_ids([item.food_id for item in items], "food_id")
    statuses = {food_id: item.status for food_id, item in zip(food_ids, items, strict=True)}
    with _context("pantry:write") as (user, repos, _):
        names = HouseholdService(user.group_id, user.household_id, repos).set_food_stock_statuses(dict(statuses))
        logger.info("MCP set_pantry_stock_statuses by user %s (%d foods)", user.id, len(statuses))
        return [
            {"foodId": str(food_id), "name": names[food_id], "status": status} for food_id, status in statuses.items()
        ]


@mcp.tool(
    description="List shopping lists in the connected household.",
    annotations=READ,
    meta=_tool_meta("list_shopping_lists"),
)
def list_shopping_lists(page: int = 1, per_page: int = 25) -> dict:
    with _context("shopping:read") as (_, repos, __):
        found = repos.group_shopping_lists.page_all(_page(page, per_page))
        return {"page": found.page, "total": found.total, "items": [_summary(item) for item in found.items]}


@mcp.tool(
    description="Read a household shopping list and its items.", annotations=READ, meta=_tool_meta("get_shopping_list")
)
def get_shopping_list(list_id: str) -> dict:
    with _context("shopping:read") as (_, repos, __):
        return _summary(_shopping_list(repos, list_id))


class ShoppingItemAdd(BaseModel):
    model_config = ConfigDict(extra="forbid")

    note: str = Field("", description="The item text, e.g. 'Milk'. Optional when food_id is set.")
    quantity: float = Field(1, gt=0)
    food_id: str | None = Field(None, description="A food ID from list_foods.")
    unit_id: str | None = Field(None, description="A unit ID from list_units.")


class ShoppingItemChange(BaseModel):
    model_config = ConfigDict(extra="forbid")

    item_id: str
    note: str | None = None
    quantity: float | None = Field(None, gt=0)
    checked: bool | None = None
    food_id: str | None = Field(None, description="A food ID from list_foods. An empty string removes the food.")
    unit_id: str | None = Field(None, description="A unit ID from list_units. An empty string removes the unit.")


def _shopping_item(item: ShoppingListItemOut) -> dict:
    return {
        "id": str(item.id),
        "display": item.display,
        "note": item.note,
        "quantity": item.quantity,
        "checked": item.checked,
        "foodId": str(item.food_id) if item.food_id else None,
        "unitId": str(item.unit_id) if item.unit_id else None,
    }


def _shopping_changes(result: ShoppingListItemsCollectionOut) -> dict:
    return {
        "created": [_shopping_item(item) for item in result.created_items],
        "updated": [_shopping_item(item) for item in result.updated_items],
        "deleted": [str(item.id) for item in result.deleted_items],
    }


@mcp.tool(
    description=(
        "Add one or more items to a household shopping list in one call. An item that matches an unchecked item "
        "already on the list, or another item in the same call, is merged into it and the quantities are added. "
        "The call adds all items or, if one item is not valid, none."
    ),
    annotations=WRITE,
    meta=_tool_meta("add_shopping_items"),
)
def add_shopping_items(list_id: str, items: list[ShoppingItemAdd]) -> dict:
    return _shopping_changes(_add_shopping_items(list_id, items))


@mcp.tool(
    description="Add an item to a household shopping list.",
    annotations=WRITE,
    meta=_tool_meta("add_shopping_item"),
)
def add_shopping_item(list_id: str, note: str, quantity: float = 1) -> dict:
    return _summary(_add_shopping_items(list_id, [ShoppingItemAdd(note=note, quantity=quantity)]))


def _add_shopping_items(list_id: str, items: list[ShoppingItemAdd]) -> ShoppingListItemsCollectionOut:
    _check_batch(items, "item")
    with _context("shopping:write") as (user, repos, __):
        list_uuid = _shopping_list(repos, list_id).id
        creates = []
        for item in items:
            food = _food(repos, item.food_id) if item.food_id else None
            unit = _unit(repos, item.unit_id) if item.unit_id else None
            if not item.note.strip() and not food:
                raise ValueError("Each item needs a note or a food_id")
            creates.append(
                ShoppingListItemCreate(
                    shopping_list_id=list_uuid,
                    note=item.note.strip(),
                    quantity=item.quantity,
                    food_id=food.id if food else None,
                    food=food,
                    unit_id=unit.id if unit else None,
                    unit=unit,
                )
            )
        result = ShoppingListService(repos).bulk_create_items(creates)
        logger.info("MCP add_shopping_items by user %s (%d items)", user.id, len(creates))
        return result


@mcp.tool(
    description=(
        "Change one or more household shopping list items in one call: check or uncheck them, or change the "
        "note, quantity, food, or unit. Leave a field out to keep its value. "
        "The call changes all items or, if one item is not valid, none."
    ),
    annotations=UPDATE,
    meta=_tool_meta("update_shopping_items"),
)
def update_shopping_items(items: list[ShoppingItemChange]) -> dict:
    return _shopping_changes(_update_shopping_items(items))


@mcp.tool(
    description="Edit an item on a household shopping list.",
    annotations=UPDATE,
    meta=_tool_meta("update_shopping_item"),
)
def update_shopping_item(item_id: str, note: str | None = None, quantity: float | None = None) -> dict:
    return _summary(_update_shopping_items([ShoppingItemChange(item_id=item_id, note=note, quantity=quantity)]))


@mcp.tool(
    description="Check or uncheck an item on a household shopping list.",
    annotations=UPDATE,
    meta=_tool_meta("set_shopping_item_checked"),
)
def set_shopping_item_checked(item_id: str, checked: bool) -> dict:
    return _summary(_update_shopping_items([ShoppingItemChange(item_id=item_id, checked=checked)]))


def _update_shopping_items(items: list[ShoppingItemChange]) -> ShoppingListItemsCollectionOut:
    _check_batch(items, "item")
    item_ids = _unique_ids([change.item_id for change in items], "item_id")
    with _context("shopping:write") as (user, repos, __):
        updates = []
        for item_id, change in zip(item_ids, items, strict=True):
            item = repos.group_shopping_list_item.get_one(item_id)
            if not item:
                raise ValueError(f"Shopping item not found: {change.item_id}")
            data = item.model_dump(mode="python")
            if change.checked is not None:
                data["checked"] = change.checked
            if change.note is not None:
                data["note"] = change.note
            if change.quantity is not None:
                data["quantity"] = change.quantity
            if change.food_id is not None:
                food = _food(repos, change.food_id) if change.food_id else None
                data["food_id"], data["food"] = (food.id, food) if food else (None, None)
            if change.unit_id is not None:
                unit = _unit(repos, change.unit_id) if change.unit_id else None
                data["unit_id"], data["unit"] = (unit.id, unit) if unit else (None, None)
            if all(
                value is None
                for value in (change.checked, change.note, change.quantity, change.food_id, change.unit_id)
            ):
                raise ValueError(f"Provide a change for item {change.item_id}")
            if any(value is not None for value in (change.note, change.quantity, change.food_id, change.unit_id)):
                data["display"] = ""
            updates.append(ShoppingListItemUpdateBulk.model_validate(data))
        result = ShoppingListService(repos).bulk_update_items(updates)
        logger.info("MCP update_shopping_items by user %s (%d items)", user.id, len(updates))
        return result


def _shopping_list(repos: AllRepositories, list_id: str) -> ShoppingListOut:
    found = repos.group_shopping_lists.get_one(_uuid(list_id, "list_id"))
    if not found:
        raise ValueError("Shopping list not found")
    return found


def _list_name(name: str) -> str:
    if not name.strip() or len(name) > 250:
        raise ValueError("Shopping list name must be 1 to 250 characters")
    return name.strip()


@mcp.tool(
    description=(
        "Remove one or more items from household shopping lists in one call. "
        "The call removes all items or, if one item is not found, none."
    ),
    annotations=UPDATE,
    meta=_tool_meta("delete_shopping_items"),
)
def delete_shopping_items(item_ids: list[str]) -> dict:
    return _shopping_changes(_delete_shopping_items(item_ids))


@mcp.tool(
    description="Remove an item from a household shopping list.",
    annotations=UPDATE,
    meta=_tool_meta("delete_shopping_item"),
)
def delete_shopping_item(item_id: str) -> dict:
    return _summary(_delete_shopping_items([item_id]))


def _delete_shopping_items(item_ids: list[str]) -> ShoppingListItemsCollectionOut:
    _check_batch(item_ids, "item")
    ids = _unique_ids(item_ids, "item_id")
    with _context("shopping:write") as (user, repos, __):
        for item_id, raw in zip(ids, item_ids, strict=True):
            if not repos.group_shopping_list_item.get_one(item_id):
                raise ValueError(f"Shopping item not found: {raw}")
        result = ShoppingListService(repos).bulk_delete_items(ids)
        logger.info("MCP delete_shopping_items by user %s (%d items)", user.id, len(ids))
        return result


@mcp.tool(
    description=(
        "Check or uncheck every item on a household shopping list, e.g. to mark the whole list as done after shopping."
    ),
    annotations=UPDATE,
    meta=_tool_meta("set_all_shopping_items_checked"),
)
def set_all_shopping_items_checked(list_id: str, checked: bool = True) -> dict:
    with _context("shopping:write") as (user, repos, __):
        shopping_list = _shopping_list(repos, list_id)
        changes = [
            ShoppingListItemUpdateBulk.model_validate({**item.model_dump(mode="python"), "checked": checked})
            for item in shopping_list.list_items
            if item.checked != checked
        ]
        result = ShoppingListService(repos).bulk_update_items(changes)
        logger.info("MCP set_all_shopping_items_checked by user %s", user.id)
        return result.model_dump(mode="json", by_alias=True)


@mcp.tool(
    description="Delete all checked items from a household shopping list.",
    annotations=UPDATE,
    meta=_tool_meta("clear_checked_shopping_items"),
)
def clear_checked_shopping_items(list_id: str) -> dict:
    with _context("shopping:write") as (user, repos, __):
        shopping_list = _shopping_list(repos, list_id)
        checked = [item.id for item in shopping_list.list_items if item.checked]
        result = ShoppingListService(repos).bulk_delete_items(checked)
        logger.info("MCP clear_checked_shopping_items by user %s", user.id)
        return result.model_dump(mode="json", by_alias=True)


@mcp.tool(
    description="Create a new household shopping list.",
    annotations=WRITE,
    meta=_tool_meta("create_shopping_list"),
)
def create_shopping_list(name: str) -> dict:
    list_name = _list_name(name)
    with _context("shopping:write") as (user, repos, __):
        created = ShoppingListService(repos).create_one_list(ShoppingListCreate(name=list_name), user.id)
        logger.info("MCP create_shopping_list by user %s", user.id)
        return _summary(created)


@mcp.tool(
    description="Rename a household shopping list.",
    annotations=UPDATE,
    meta=_tool_meta("rename_shopping_list"),
)
def rename_shopping_list(list_id: str, name: str) -> dict:
    list_name = _list_name(name)
    with _context("shopping:write") as (user, repos, __):
        shopping_list = _shopping_list(repos, list_id)
        updated = repos.group_shopping_lists.patch(shopping_list.id, {"name": list_name})
        logger.info("MCP rename_shopping_list by user %s", user.id)
        return {"id": str(updated.id), "name": updated.name}


@mcp.tool(
    description="Delete a household shopping list and all its items. This cannot be undone.",
    annotations=UPDATE,
    meta=_tool_meta("delete_shopping_list"),
)
def delete_shopping_list(list_id: str) -> dict:
    with _context("shopping:write") as (user, repos, __):
        shopping_list = _shopping_list(repos, list_id)
        repos.group_shopping_lists.delete(shopping_list.id)
        logger.info("MCP delete_shopping_list by user %s", user.id)
        return {"deleted": {"id": str(shopping_list.id), "name": shopping_list.name}}


class ShoppingRecipeAdd(BaseModel):
    model_config = ConfigDict(extra="forbid")

    recipe_id: str = Field(description="A recipe ID from search_recipes.")
    scale: float = Field(
        1, gt=0, description="How many times the recipe's ingredients to add, e.g. 2 for a double batch."
    )


@mcp.tool(
    description=(
        "Add the ingredients of one or more recipes to a household shopping list, as the recipe page's "
        "'Add to shopping list' does. Ingredients that match items already on the list are merged into them."
    ),
    annotations=WRITE,
    meta=_tool_meta("add_recipes_to_shopping_list"),
)
def add_recipes_to_shopping_list(list_id: str, recipes: list[ShoppingRecipeAdd]) -> dict:
    _check_batch(recipes, "recipe")
    with _context("shopping:write") as (user, repos, __):
        shopping_list = _shopping_list(repos, list_id)
        group_recipes = get_repositories(repos.session, group_id=user.group_id, household_id=None).recipes
        params = []
        for recipe in recipes:
            recipe_uuid = _uuid(recipe.recipe_id, "recipe_id")
            if not group_recipes.get_one(recipe_uuid, "id"):
                raise ValueError(f"Recipe not found: {recipe.recipe_id}")
            params.append(
                ShoppingListAddRecipeParamsBulk(recipe_id=recipe_uuid, recipe_increment_quantity=recipe.scale)
            )
        _, changes = ShoppingListService(repos).add_recipe_ingredients_to_list(shopping_list.id, params)
        logger.info("MCP add_recipes_to_shopping_list by user %s (%d recipes)", user.id, len(params))
        return _shopping_changes(changes)
