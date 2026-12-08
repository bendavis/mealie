import logging
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit

from rapidfuzz import fuzz

from mealie.repos.repository_recipes import RepositoryRecipes
from mealie.schema.ai.jev import JevDuplicateRecipe
from mealie.schema.recipe.recipe import RecipeDraft, RecipeOut

from .jev import JevError, JevService

logger = logging.getLogger(__name__)


class PossibleDuplicate(Exception):
    def __init__(self, recipe: JevDuplicateRecipe) -> None:
        self.recipe = recipe


def _source_key(url: str | None) -> str | None:
    if not url:
        return None
    try:
        parts = urlsplit(url.strip())
    except ValueError:
        return None
    if parts.scheme not in ("http", "https") or not parts.hostname:
        return None
    query = urlencode(
        sorted(
            (key, value)
            for key, value in parse_qsl(parts.query, keep_blank_values=True)
            if not key.casefold().startswith("utm_")
        )
    )
    return urlunsplit((parts.scheme, parts.netloc.casefold(), parts.path.rstrip("/") or "/", query, ""))


async def reject_duplicate(recipe: RecipeDraft, repo: RepositoryRecipes, encrypted_key: str | None) -> None:
    source = _source_key(recipe.org_url)
    name = (recipe.name or "").strip().casefold()
    if not source and (not name or not encrypted_key):
        return

    candidates = repo.get_search_candidates()
    for candidate in candidates:
        if source is not None and source == _source_key(candidate.source_url):
            raise PossibleDuplicate(JevDuplicateRecipe(name=candidate.name, slug=candidate.slug))
    if not name or not encrypted_key:
        return

    draft_ingredients = [
        ingredient.display
        or ingredient.original_text
        or ingredient.note
        or (ingredient.food.name if ingredient.food else "")
        for ingredient in recipe.recipe_ingredient
    ]
    draft_ingredients = [ingredient.strip() for ingredient in draft_ingredients if ingredient.strip()]
    if not draft_ingredients:
        return

    similar = sorted(
        ((fuzz.WRatio(name, other.name.casefold()), other.slug) for other in candidates),
        reverse=True,
    )
    shortlist: dict[str, RecipeOut] = {}
    for _, slug in [item for item in similar if item[0] >= 55][:8]:
        if existing := repo.get_one(slug, "slug"):
            shortlist[f"recipe_{len(shortlist)}"] = existing
    if not shortlist:
        return

    state = {
        "imported": {
            "name": recipe.name,
            "ingredients": "\n".join(draft_ingredients)[:3000],
            "method": "\n".join(step.text for step in recipe.recipe_instructions if step.text)[:2500],
        },
        "existing": {
            key: {
                "name": other.name,
                "ingredients": "\n".join(item.display or item.note or "" for item in other.recipe_ingredient)[:3000],
                "method": "\n".join(step.text for step in other.recipe_instructions if step.text)[:2500],
            }
            for key, other in shortlist.items()
        },
    }
    try:
        scores = await JevService(encrypted_key).evaluate(
            state,
            {
                key: (
                    f"Are `imported` and `existing.{key}` versions of the same recipe given their ingredients "
                    "and cooking method? Consider material differences in flavoring and technique."
                )
                for key in shortlist
            },
        )
    except JevError:
        logger.warning("Jev duplicate checking was unavailable")
        return
    best = max(scores, key=scores.__getitem__)
    if scores[best] >= 0.9:
        match = shortlist[best]
        raise PossibleDuplicate(JevDuplicateRecipe(name=match.name, slug=match.slug))
