import logging
from itertools import batched

from rapidfuzz import fuzz, process

from mealie.db.models.recipe.ingredient import IngredientFoodModel
from mealie.schema.recipe.recipe_ingredient import IngredientFoodOut, ParsedIngredient
from mealie.services.parser_services._base import DataMatcher

from .jev import JevError, JevService

logger = logging.getLogger(__name__)
MATCH_THRESHOLD = 0.85
MATCH_MARGIN = 0.15


async def match_unresolved_foods(parsed: list[ParsedIngredient], matcher: DataMatcher) -> None:
    if not any(item.ingredient.food and not item.ingredient.food.id for item in parsed):
        return
    key = matcher.repos.group_ai_provider_settings.get_jev_key()
    if not key:
        return

    rows: list[tuple[ParsedIngredient, str, list[IngredientFoodOut]]] = []
    aliases = matcher.foods_by_alias
    for item in parsed:
        food = item.ingredient.food
        if not food or food.id:
            continue
        query = IngredientFoodModel.normalize(food.name)
        if not query:
            continue
        found: dict[str, IngredientFoodOut] = {}
        for alias, _, _ in process.extract(query, aliases.keys(), scorer=fuzz.WRatio, limit=28, score_cutoff=30):
            candidate = aliases[alias]
            found.setdefault(str(candidate.id), candidate)
            if len(found) == 8:
                break
        if found:
            rows.append((item, food.name, list(found.values())))

    if not rows:
        return

    try:
        jev = JevService(key)
        matches: list[tuple[ParsedIngredient, IngredientFoodOut, float]] = []
        for batch in batched(rows, 10, strict=False):
            state = {
                f"line_{i}": {
                    "text": (item.input or item.ingredient.original_text or name)[:500],
                    "parsed_food": name,
                    "foods": {f"food_{j}": food.name for j, food in enumerate(foods)},
                }
                for i, (item, name, foods) in enumerate(batch)
            }
            questions = {
                f"line_{i}_food_{j}": (
                    f"Is `line_{i}.foods.food_{j}` the same ingredient as `line_{i}.parsed_food` "
                    f"in the recipe line `line_{i}.text`? Consider the food's form and variety."
                )
                for i, (_, _, foods) in enumerate(batch)
                for j in range(len(foods))
            }
            scores = await jev.evaluate(state, questions)
            for i, (item, _, foods) in enumerate(batch):
                ranked = sorted(((scores[f"line_{i}_food_{j}"], j) for j in range(len(foods))), reverse=True)
                score, best = ranked[0]
                runner_up = ranked[1][0] if len(ranked) > 1 else 0.0
                if score >= MATCH_THRESHOLD and score - runner_up >= MATCH_MARGIN:
                    matches.append((item, foods[best], score))
    except JevError:
        logger.warning("Jev ingredient matching was unavailable")
        return

    for item, food, score in matches:
        item.ingredient.food = food
        item.confidence.food = score
        confidence = item.confidence
        values = [
            value for value in (score, confidence.quantity, confidence.unit, confidence.comment) if value is not None
        ]
        confidence.average = sum(values) / len(values)
