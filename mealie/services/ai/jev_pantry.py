from datetime import datetime, time, timedelta
from uuid import UUID

from mealie.repos.repository_factory import AllRepositories
from mealie.repos.repository_recipes import RepositoryRecipes
from mealie.schema.ai.jev import JevPantryPlanOut, JevPantryPlanRequest, JevPantrySuggestion
from mealie.schema.meal_plan.new_meal import PlanEntryType

from .jev import JevService


async def pantry_plan(
    jev: JevService,
    repos: AllRepositories,
    recipes: RepositoryRecipes,
    household_id: UUID,
    request: JevPantryPlanRequest,
) -> JevPantryPlanOut:
    days = [request.start_date + timedelta(days=offset) for offset in range(7)]
    plans = repos.meals.get_meals_by_date_range(
        datetime.combine(days[0], time.min), datetime.combine(days[-1], time.min)
    )
    occupied_dinners = {plan.date for plan in plans if plan.entry_type == PlanEntryType.dinner}
    open_dates = [day for day in days if day not in occupied_dinners]
    statuses = repos.ingredient_foods.get_stock_statuses(household_id)
    available = {food_id for food_id, status in statuses.items() if status == "in_stock"}
    low = {food_id for food_id, status in statuses.items() if status == "low"}
    result = JevPantryPlanOut(open_dates=open_dates, pantry_available=bool(available), suggestions=[])
    if not open_dates or not available:
        return result

    planned_ids = {plan.recipe_id for plan in plans if plan.recipe_id}
    candidates = [
        recipe
        for recipe in recipes.get_search_candidates()
        if recipe.id not in planned_ids
        and available.intersection(recipe.foods)
        and (
            request.max_minutes is None
            or (recipe.total_time_seconds is not None and recipe.total_time_seconds <= 60 * request.max_minutes)
        )
    ]
    candidates.sort(
        key=lambda recipe: (
            -len(available.intersection(recipe.foods)) / max(len(recipe.foods), len(recipe.ingredients)),
            -len(available.intersection(recipe.foods)),
            len(low.intersection(recipe.foods)),
            recipe.name.casefold(),
            recipe.slug,
        )
    )
    shortlist = {f"recipe_{index}": recipe for index, recipe in enumerate(candidates[:16])}
    repos.session.close()

    def names(food_ids: set[UUID], foods: dict[UUID, str]) -> list[str]:
        return sorted((foods[food_id] for food_id in food_ids.intersection(foods)), key=str.casefold)

    state = {
        "request": request.prompt.strip() or "A practical dinner that uses ingredients already in the pantry.",
        "recipes": {
            key: {
                "name": recipe.name,
                "ingredients": "\n".join(recipe.ingredients)[:4000],
                "in_stock": names(available, recipe.foods),
                "low_stock": names(low, recipe.foods),
            }
            for key, recipe in shortlist.items()
        },
    }
    scores = await jev.evaluate(
        state,
        {
            key: (
                f"Is `recipes.{key}` a good pantry-first dinner for the user's `request`? "
                "Consider its ingredients and the pantry foods listed."
            )
            for key in shortlist
        },
    )
    ranked = sorted(shortlist, key=lambda key: -scores[key])
    result.suggestions = [
        JevPantrySuggestion(
            recipe_id=recipe.id,
            date=day,
            name=recipe.name,
            slug=recipe.slug,
            probability=scores[key],
            pantry_foods=names(available, recipe.foods),
            low_stock_foods=names(low, recipe.foods),
        )
        for day, key in zip(open_dates, ranked, strict=False)
        for recipe in (shortlist[key],)
    ]
    return result
