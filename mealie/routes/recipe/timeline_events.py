import shutil
from collections import Counter
from dataclasses import dataclass, field
from datetime import UTC, date, datetime, timedelta
from functools import cached_property
from typing import Any

from fastapi import Depends, File, Form, HTTPException
from pydantic import UUID4

from mealie.lang.providers import get_locale_provider
from mealie.repos.all_repositories import get_repositories
from mealie.routes._base import BaseCrudController, controller
from mealie.routes._base.mixins import HttpRepo
from mealie.routes._base.permissions import forbidden
from mealie.routes._base.routers import MealieCrudRoute, UserAPIRouter
from mealie.schema._mealie.mealie_model import MealieOutModel
from mealie.schema.recipe.recipe_timeline_events import (
    RecipeTimelineEventCreate,
    RecipeTimelineEventIn,
    RecipeTimelineEventOut,
    RecipeTimelineEventPagination,
    RecipeTimelineEventUpdate,
    TimelineEventImage,
    TimelineEventType,
)
from mealie.schema.recipe.request_helpers import UpdateImageResponse
from mealie.schema.response.pagination import PaginationQuery
from mealie.services import urls
from mealie.services.event_bus_service.event_types import EventOperation, EventRecipeTimelineEventData, EventTypes
from mealie.services.recipe.recipe_data_service import RecipeDataService


class TimelineTopRecipe(MealieOutModel):
    recipe_id: UUID4
    name: str
    slug: str
    cook_count: int


class TimelineOverdueRecipe(MealieOutModel):
    recipe_id: UUID4
    name: str
    slug: str
    days_since_made: int
    rating: float | None = None


class TimelineCategoryStat(MealieOutModel):
    name: str
    count: int
    pct: float


class TimelineIngredientStat(MealieOutModel):
    name: str
    count: int


class TimelineNoteItem(MealieOutModel):
    recipe_slug: str
    recipe_name: str
    note: str
    date_iso: str
    rating: float | None = None


class TimelineStatsOut(MealieOutModel):
    current_streak_days: int = 0
    best_streak_days: int = 0
    meals_cooked_ytd: int = 0
    estimated_saved_usd: float = 0.0
    heatmap: dict[str, int] = {}
    top_recipes: list[TimelineTopRecipe] = []
    overdue_recipes: list[TimelineOverdueRecipe] = []
    unique_recipes_cooked: int = 0
    total_library_recipes: int = 0
    library_coverage_pct: float = 0.0
    variety_score_pct: float = 100.0
    avg_cost_per_serving_usd: float = 0.0
    avg_calories_per_serving: int = 0
    avg_protein_g: float = 0.0
    category_breakdown: list[TimelineCategoryStat] = []
    top_ingredients: list[TimelineIngredientStat] = []
    recent_notes: list[TimelineNoteItem] = []


router = UserAPIRouter(route_class=MealieCrudRoute, prefix="/timeline/events")


@controller(router)
class RecipeTimelineEventsController(BaseCrudController):
    @cached_property
    def repo(self):
        return self.repos.recipe_timeline_events

    @cached_property
    def group_recipes(self):
        return get_repositories(self.session, group_id=self.group_id, household_id=None).recipes

    @cached_property
    def mixins(self):
        return HttpRepo[RecipeTimelineEventCreate, RecipeTimelineEventOut, RecipeTimelineEventUpdate](
            self.repo,
            self.logger,
            self.registered_exceptions,
        )

    def _check_event_belongs_to_user(self, item_id: UUID4) -> RecipeTimelineEventOut:
        event = self.mixins.get_one(item_id)
        if event.user_id != self.user.id and not self.user.admin:
            raise forbidden("Timeline event does not belong to user")
        return event

    def _translate_event_subject(self, event: RecipeTimelineEventOut) -> None:
        """Translate auto-generated event subjects into the request's locale.

        - ``system`` events store a bare i18n key (e.g. ``recipe.recipe-created``).
        - ``info`` events store ``<i18n-key>|<name>`` (e.g. ``recipe.made-this-for-dinner|Alice``).

        Falls back to en-US when the requested locale has not been translated yet.
        Events with plain-text subjects (created before this change) are returned unchanged.
        """
        if event.event_type == TimelineEventType.system.value:
            event.subject = self.t(event.subject)
        elif event.event_type == TimelineEventType.info.value and "|" in event.subject:
            key, _, name = event.subject.partition("|")
            if key.startswith("recipe."):
                translated = self.t(key, name=name)
                if translated == key:
                    translated = get_locale_provider("en-US").t(key, name=name)
                if translated != key:
                    event.subject = translated

    @router.get("", response_model=RecipeTimelineEventPagination)
    def get_all(self, q: PaginationQuery = Depends(PaginationQuery)):
        response = self.repo.page_all(
            pagination=q,
            override=RecipeTimelineEventOut,
        )

        for event in response.items:
            self._translate_event_subject(event)

        response.set_pagination_guides(router.url_path_for("get_all"), q.model_dump())
        return response

    @router.post("", response_model=RecipeTimelineEventOut, status_code=201)
    def create_one(self, data: RecipeTimelineEventIn):
        data.user_id = self.user.id

        recipe = self.group_recipes.get_one(data.recipe_id, "id")
        if not recipe:
            raise HTTPException(status_code=404, detail="recipe not found")

        event_data = data.cast(RecipeTimelineEventCreate)
        event = self.mixins.create_one(event_data)

        self.publish_event(
            event_type=EventTypes.recipe_updated,
            document_data=EventRecipeTimelineEventData(
                operation=EventOperation.create, recipe_slug=recipe.slug, recipe_timeline_event_id=event.id
            ),
            group_id=recipe.group_id,
            household_id=recipe.household_id,
            message=self.t(
                "notifications.generic-updated-with-url",
                name=recipe.name,
                url=urls.recipe_url(self.group.slug, recipe.slug, self.settings.BASE_URL),
            ),
        )

        return event

    @router.get("/stats", response_model=TimelineStatsOut)
    def get_stats(self):
        """Returns cooking streak, YTD meals cooked, 16-week heatmap, Hall of Fame, and overdue high-rated recipes."""
        today = datetime.now(UTC).date()
        start_of_year = date(today.year, 1, 1)
        heatmap_start = today - timedelta(days=111)

        events = self.repo.get_all()
        cooked_dates: set[date] = set()
        heatmap_counts: Counter[str] = Counter()
        recipe_counts: Counter[UUID4] = Counter()
        last_made_by_recipe: dict[UUID4, date] = {}
        ytd_count = 0

        for ev in events:
            ev_date = (ev.timestamp or ev.created_at or datetime.now(UTC)).date()
            if ev.event_type != TimelineEventType.system.value:
                cooked_dates.add(ev_date)
                if ev_date >= start_of_year:
                    ytd_count += 1
                if ev_date >= heatmap_start:
                    heatmap_counts[ev_date.isoformat()] += 1
                recipe_counts[ev.recipe_id] += 1
                if ev.recipe_id not in last_made_by_recipe or ev_date > last_made_by_recipe[ev.recipe_id]:
                    last_made_by_recipe[ev.recipe_id] = ev_date

        current_streak, best_streak = _streaks(cooked_dates, today)

        # Resolve recipe metadata for top, overdue, categories, ingredients, macros, and notes
        all_library = self.group_recipes.get_all()
        total_library = len(all_library)
        recipe_cache: dict[UUID4, object] = {}

        def _load_recipe(rid: UUID4):
            if rid not in recipe_cache:
                recipe_cache[rid] = self.group_recipes.get_one(rid, "id")
            return recipe_cache[rid]

        top_recipes: list[TimelineTopRecipe] = []
        for rid, cnt in recipe_counts.most_common(5):
            rec = _load_recipe(rid)
            if rec:
                top_recipes.append(TimelineTopRecipe(recipe_id=rec.id, name=rec.name, slug=rec.slug, cook_count=cnt))

        overdue: list[TimelineOverdueRecipe] = []
        for rid, last_d in last_made_by_recipe.items():
            days_ago = (today - last_d).days
            if days_ago >= 21:
                rec = _load_recipe(rid)
                if rec:
                    overdue.append(
                        TimelineOverdueRecipe(
                            recipe_id=rec.id,
                            name=rec.name,
                            slug=rec.slug,
                            days_since_made=days_ago,
                            rating=rec.rating,
                        )
                    )
        overdue.sort(key=lambda x: (-(x.rating or 0.0), -x.days_since_made))

        # Category mix, ingredients, macros, and cost of cooked dishes, or of a library sample when nothing was cooked
        sample_pairs = list(recipe_counts.items()) if recipe_counts else [(r.id, 1) for r in all_library[:30]]
        mix = _dish_mix([(rec, weight) for rid, weight in sample_pairs if (rec := _load_recipe(rid))])
        cat_counts, ing_counts = mix.categories, mix.ingredients
        cal_vals, prot_vals, cost_vals = mix.calories, mix.protein, mix.cost

        total_cat = sum(cat_counts.values()) or 1
        category_breakdown = [
            TimelineCategoryStat(name=name, count=cnt, pct=round(cnt * 100.0 / total_cat, 1))
            for name, cnt in cat_counts.most_common(6)
        ]
        top_ingredients = [TimelineIngredientStat(name=name, count=cnt) for name, cnt in ing_counts.most_common(8)]

        # Recent cook notes / tasting log
        recent_notes: list[TimelineNoteItem] = []
        for ev in sorted(
            events, key=lambda e: e.timestamp or e.created_at or datetime.min.replace(tzinfo=UTC), reverse=True
        ):
            msg = (ev.message or "").strip()
            if msg and ev.event_type != TimelineEventType.system.value:
                rec = _load_recipe(ev.recipe_id)
                if rec:
                    ev_d = (ev.timestamp or ev.created_at or datetime.now(UTC)).date().isoformat()
                    recent_notes.append(
                        TimelineNoteItem(
                            recipe_slug=rec.slug,
                            recipe_name=rec.name,
                            note=msg,
                            date_iso=ev_d,
                            rating=rec.rating,
                        )
                    )
            if len(recent_notes) >= 6:
                break

        unique_cooked = len(recipe_counts)
        total_cooks = sum(recipe_counts.values())
        coverage_pct = round((unique_cooked * 100.0 / total_library), 1) if total_library else 0.0
        variety_pct = round((unique_cooked * 100.0 / total_cooks), 1) if total_cooks else 100.0

        return TimelineStatsOut(
            current_streak_days=current_streak,
            best_streak_days=best_streak,
            meals_cooked_ytd=ytd_count,
            estimated_saved_usd=round(ytd_count * 7.7, 2),
            heatmap=dict(heatmap_counts),
            top_recipes=top_recipes,
            overdue_recipes=overdue[:4],
            unique_recipes_cooked=unique_cooked,
            total_library_recipes=total_library,
            library_coverage_pct=coverage_pct,
            variety_score_pct=variety_pct,
            avg_cost_per_serving_usd=round(sum(cost_vals) / len(cost_vals), 2) if cost_vals else 0.0,
            avg_calories_per_serving=round(sum(cal_vals) / len(cal_vals)) if cal_vals else 0,
            avg_protein_g=round(sum(prot_vals) / len(prot_vals), 1) if prot_vals else 0.0,
            category_breakdown=category_breakdown,
            top_ingredients=top_ingredients,
            recent_notes=recent_notes,
        )

    @router.get("/{item_id}", response_model=RecipeTimelineEventOut)
    def get_one(self, item_id: UUID4):
        event = self.mixins.get_one(item_id)
        self._translate_event_subject(event)
        return event

    @router.put("/{item_id}", response_model=RecipeTimelineEventOut)
    def update_one(self, item_id: UUID4, data: RecipeTimelineEventUpdate):
        self._check_event_belongs_to_user(item_id)
        event = self.mixins.patch_one(data, item_id)
        if data.image == TimelineEventImage.does_not_have_image.value:
            RecipeDataService(event.recipe_id).delete_image(event.image_dir)

        recipe = self.group_recipes.get_one(event.recipe_id, "id")
        if recipe:
            self.publish_event(
                event_type=EventTypes.recipe_updated,
                document_data=EventRecipeTimelineEventData(
                    operation=EventOperation.update, recipe_slug=recipe.slug, recipe_timeline_event_id=event.id
                ),
                group_id=recipe.group_id,
                household_id=recipe.household_id,
                message=self.t(
                    "notifications.generic-updated-with-url",
                    name=recipe.name,
                    url=urls.recipe_url(self.group.slug, recipe.slug, self.settings.BASE_URL),
                ),
            )

        return event

    @router.delete("/{item_id}", response_model=RecipeTimelineEventOut)
    def delete_one(self, item_id: UUID4):
        self._check_event_belongs_to_user(item_id)
        event = self.mixins.delete_one(item_id)
        if event.image_dir.exists():
            try:
                shutil.rmtree(event.image_dir)
            except FileNotFoundError:
                pass

        recipe = self.group_recipes.get_one(event.recipe_id, "id")
        if recipe:
            self.publish_event(
                event_type=EventTypes.recipe_updated,
                document_data=EventRecipeTimelineEventData(
                    operation=EventOperation.delete, recipe_slug=recipe.slug, recipe_timeline_event_id=event.id
                ),
                group_id=recipe.group_id,
                household_id=recipe.household_id,
                message=self.t(
                    "notifications.generic-updated-with-url",
                    name=recipe.name,
                    url=urls.recipe_url(self.group.slug, recipe.slug, self.settings.BASE_URL),
                ),
            )

        return event

    # ==================================================================================================================
    # Image and Assets

    @router.put("/{item_id}/image", response_model=UpdateImageResponse)
    def update_event_image(self, item_id: UUID4, image: bytes = File(...), extension: str = Form(...)):
        event = self._check_event_belongs_to_user(item_id)
        data_service = RecipeDataService(event.recipe_id)
        data_service.write_image(image, extension, event.image_dir)

        if event.image != TimelineEventImage.has_image.value:
            event.image = TimelineEventImage.has_image
            event = self.mixins.patch_one(event.cast(RecipeTimelineEventUpdate), event.id)
            recipe = self.group_recipes.get_one(event.recipe_id, "id")
            if recipe:
                self.publish_event(
                    event_type=EventTypes.recipe_updated,
                    document_data=EventRecipeTimelineEventData(
                        operation=EventOperation.update, recipe_slug=recipe.slug, recipe_timeline_event_id=event.id
                    ),
                    group_id=recipe.group_id,
                    household_id=recipe.household_id,
                    message=self.t(
                        "notifications.generic-updated-with-url",
                        name=recipe.name,
                        url=urls.recipe_url(self.group.slug, recipe.slug, self.settings.BASE_URL),
                    ),
                )

        return UpdateImageResponse(image=TimelineEventImage.has_image.value)


def _streaks(cooked_dates: set[date], today: date) -> tuple[int, int]:
    """The current and the best run of consecutive cooked days. The current run may start yesterday."""
    current_streak = 0
    cursor = today
    while cursor in cooked_dates or (cursor == today and (today - timedelta(days=1)) in cooked_dates):
        if cursor in cooked_dates:
            current_streak += 1
        elif cursor == today:
            cursor -= timedelta(days=1)
            continue
        else:
            break
        cursor -= timedelta(days=1)

    best_streak = 0
    run = 0
    prev_d: date | None = None
    for d in sorted(cooked_dates):
        run = run + 1 if (prev_d and (d - prev_d).days == 1) else 1
        best_streak = max(best_streak, run)
        prev_d = d
    return current_streak, best_streak


def _first_number(raw: object) -> float | None:
    """The digits and dots of a nutrition value as a number, e.g. "420 kcal" -> 420.0."""
    digits = "".join(ch for ch in str(raw) if ch.isdigit() or ch == ".")
    if not digits:
        return None
    try:
        return float(digits)
    except ValueError:
        return None


@dataclass
class _DishMix:
    categories: Counter[str] = field(default_factory=Counter)
    ingredients: Counter[str] = field(default_factory=Counter)
    calories: list[float] = field(default_factory=list)
    protein: list[float] = field(default_factory=list)
    cost: list[float] = field(default_factory=list)


def _dish_mix(recipes: list[tuple[Any, int]]) -> _DishMix:
    """Counts categories and ingredients, weighted by cook count, and collects calories, protein, and cost."""
    mix = _DishMix()
    for rec, weight in recipes:
        cats = getattr(rec, "recipe_category", None) or []
        if cats:
            for c in cats:
                if c.name:
                    mix.categories[c.name] += weight
        else:
            mix.categories["Uncategorized"] += weight

        ings = getattr(rec, "recipe_ingredient", None) or []
        mix.cost.append(max(2.25, round(len(ings) * 0.72, 2)))
        for ing in ings:
            fname = (ing.food.name if ing.food and ing.food.name else "").strip()
            if fname and len(fname) > 2:
                mix.ingredients[fname.title()] += weight

        nut = getattr(rec, "nutrition", None)
        if nut:
            for attr, bucket in (("calories", mix.calories), ("protein_content", mix.protein)):
                raw = getattr(nut, attr, None)
                if raw and (value := _first_number(raw)) is not None:
                    bucket.append(value)
    return mix
