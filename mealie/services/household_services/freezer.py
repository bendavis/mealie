from datetime import date

from pydantic import UUID4

from mealie.core.exceptions import NoEntryFound
from mealie.repos.all_repositories import get_repositories
from mealie.repos.repository_factory import AllRepositories
from mealie.schema.household.freezer import (
    FreezerItemCreate,
    FreezerItemOut,
    FreezerItemSave,
    FreezerMealIngredientOut,
    FreezerScheduleUpdate,
)
from mealie.schema.recipe.recipe_ingredient import IngredientFoodOut, IngredientUnitOut
from mealie.services._base_service import BaseService


class FreezerService(BaseService):
    def __init__(self, repos: AllRepositories, group_id: UUID4, household_id: UUID4) -> None:
        super().__init__()
        self.repos = repos
        self.group_id = group_id
        self.household_id = household_id

    def list_items(self) -> list[FreezerItemOut]:
        return self.repos.freezer_items.get_all(order_by="name", order_descending=False)

    def _validate_food(self, data: FreezerItemCreate) -> None:
        if data.food_id and not self.repos.ingredient_foods.get_one(data.food_id):
            raise NoEntryFound("Food not found")

    def _require_items(self, item_ids: list[UUID4]) -> None:
        if len(set(item_ids)) != len(item_ids):
            raise ValueError("Each freezer item may occur only once")
        for item_id in item_ids:
            if self.repos.freezer_items.get_one(item_id) is None:
                raise NoEntryFound(f"Freezer item not found: {item_id}")

    def _validate_plan(self, plan: FreezerScheduleUpdate) -> None:
        if plan.meal_plan_id is not None:
            meal = self.repos.meals.get_one(plan.meal_plan_id)
            if meal is None:
                raise NoEntryFound("Meal plan entry not found")
            if meal.end_date or meal.cooked:
                raise ValueError("Choose a dated meal that hasn't been cooked")
            if (meal.date - date.min).days < (plan.thaw_days or 0):
                raise ValueError("Pull date is outside the supported date range")

    def add_item(self, data: FreezerItemCreate) -> FreezerItemOut:
        return self.add_items([data])[0]

    def add_items(self, items: list[FreezerItemCreate]) -> list[FreezerItemOut]:
        """Adds all items in one commit, or none if one names a food that doesn't exist."""
        for data in items:
            self._validate_food(data)
        return self.repos.freezer_items.create_many(
            [data.cast(FreezerItemSave, group_id=self.group_id, household_id=self.household_id) for data in items]
        )

    def update_item(self, item_id: UUID4, data: FreezerItemCreate) -> FreezerItemOut:
        return self.update_items([(item_id, data)])[0]

    def update_items(self, changes: list[tuple[UUID4, FreezerItemCreate]]) -> list[FreezerItemOut]:
        """Checks every item and food before it changes any."""
        self._require_items([item_id for item_id, _ in changes])
        for _, data in changes:
            self._validate_food(data)
        return [self.repos.freezer_items.update(item_id, data) for item_id, data in changes]

    def take_out(self, item_id: UUID4) -> FreezerItemOut:
        return self.take_out_items([item_id])[0]

    def take_out_items(self, item_ids: list[UUID4]) -> list[FreezerItemOut]:
        """Removes all items in one commit, or none if one is not in the household."""
        self._require_items(item_ids)
        removed = {item.id: item for item in self.repos.freezer_items.delete_many(item_ids)}
        return [removed[item_id] for item_id in item_ids]

    def schedule(self, item_id: UUID4, plan: FreezerScheduleUpdate) -> FreezerItemOut:
        return self.schedule_items([(item_id, plan)])[0]

    def schedule_items(self, plans: list[tuple[UUID4, FreezerScheduleUpdate]]) -> list[FreezerItemOut]:
        """Checks every item and meal before it schedules any."""
        self._require_items([item_id for item_id, _ in plans])
        for _, plan in plans:
            self._validate_plan(plan)
        return [
            self.repos.freezer_items.update(
                item_id,
                {"meal_plan_id": plan.meal_plan_id, "planned_date": plan.cook_date, "thaw_days": plan.thaw_days},
            )
            for item_id, plan in plans
        ]

    def meal_options(self, meal_plan_id: int) -> list[FreezerMealIngredientOut]:
        meal = self.repos.meals.get_one(meal_plan_id)
        if meal is None:
            raise NoEntryFound("Meal plan entry not found")
        if not meal.recipe_id or meal.cooked or meal.end_date:
            return []
        group_repos = get_repositories(self.repos.session, group_id=self.group_id, household_id=None)
        recipe = group_repos.recipes.get_one(meal.recipe_id, "id")
        if recipe is None:
            return []

        items = [
            item
            for item in self.list_items()
            if item.meal_plan_id == meal_plan_id or (item.meal_plan_id is None and item.cook_date is None)
        ]
        options = []
        for ingredient in recipe.recipe_ingredient:
            if not isinstance(food := ingredient.food, IngredientFoodOut):
                continue
            matches = [
                item
                for item in items
                if item.food_id == food.id or (item.food_id is None and item.name.casefold() == food.name.casefold())
            ]
            if matches:
                options.append(
                    FreezerMealIngredientOut(
                        name=food.name,
                        food_id=food.id,
                        display=ingredient.display,
                        quantity=(ingredient.quantity or 1) * meal.recipe_scale,
                        unit_id=ingredient.unit.id if isinstance(ingredient.unit, IngredientUnitOut) else None,
                        freezer_items=matches,
                    )
                )
        return options
