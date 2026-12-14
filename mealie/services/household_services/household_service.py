from datetime import UTC, datetime
from uuid import UUID

from pydantic import UUID4

from mealie.core import exceptions
from mealie.repos.all_repositories import get_repositories
from mealie.repos.repository_factory import AllRepositories
from mealie.schema.household import HouseholdCreate, HouseholdRecipeSummary
from mealie.schema.household.household import HouseholdRecipeCreate, HouseholdRecipeUpdate
from mealie.schema.household.household_preferences import HouseholdPreferencesCreate, HouseholdPreferencesSave
from mealie.schema.household.household_statistics import HouseholdStatistics
from mealie.schema.recipe.recipe import RecipeOut
from mealie.schema.recipe.recipe_ingredient import IngredientFoodOut
from mealie.services._base_service import BaseService


class HouseholdService(BaseService):
    def __init__(self, group_id: UUID4, household_id: UUID4, repos: AllRepositories):
        self.group_id = group_id
        self.household_id = household_id
        self.repos = repos
        super().__init__()

    def _get_recipe(self, recipe_slug: str | UUID) -> RecipeOut | None:
        key = "id"
        if not isinstance(recipe_slug, UUID):
            try:
                UUID(recipe_slug)
            except ValueError:
                key = "slug"

        cross_household_recipes = get_repositories(
            self.repos.session, group_id=self.group_id, household_id=None
        ).recipes
        return cross_household_recipes.get_one(recipe_slug, key)

    @staticmethod
    def create_household(
        repos: AllRepositories, h_base: HouseholdCreate, prefs: HouseholdPreferencesCreate | None = None
    ):
        new_household = repos.households.create(h_base)
        if prefs is None:
            group = repos.groups.get_one(new_household.group_id)
            if group and group.preferences:
                prefs = HouseholdPreferencesCreate(
                    private_household=group.preferences.private_group,
                    recipe_public=not group.preferences.private_group,
                )
            else:
                prefs = HouseholdPreferencesCreate()
        save_prefs = prefs.cast(HouseholdPreferencesSave, household_id=new_household.id)

        household_repos = get_repositories(
            repos.session, group_id=new_household.group_id, household_id=new_household.id
        )
        household_repos.household_preferences.create(save_prefs)
        return new_household

    def calculate_statistics(
        self, group_id: UUID4 | None = None, household_id: UUID4 | None = None
    ) -> HouseholdStatistics:
        """
        calculate_statistics calculates the statistics for the group and returns
        a HouseholdStatistics object.
        """
        group_id = group_id or self.group_id
        household_id = household_id or self.household_id

        return self.repos.households.statistics(group_id, household_id)

    def get_household_recipe(self, recipe_slug: str) -> HouseholdRecipeSummary | None:
        """Returns recipe data for the current household"""
        recipe = self._get_recipe(recipe_slug)
        if not recipe:
            return None

        household_recipe_out = self.repos.household_recipes.get_by_recipe(recipe.id)
        if household_recipe_out:
            return household_recipe_out.cast(HouseholdRecipeSummary)
        else:
            return HouseholdRecipeSummary(recipe_id=recipe.id)

    def set_household_recipe(self, recipe_slug: str | UUID, data: HouseholdRecipeUpdate) -> HouseholdRecipeSummary:
        """Sets the household's recipe data"""
        recipe = self._get_recipe(recipe_slug)
        if not recipe:
            raise exceptions.NoEntryFound("Recipe not found.")

        existing_household_recipe = self.repos.household_recipes.get_by_recipe(recipe.id)

        if existing_household_recipe:
            updated_data = existing_household_recipe.cast(HouseholdRecipeUpdate, **data.model_dump())
            household_recipe_out = self.repos.household_recipes.patch(existing_household_recipe.id, updated_data)
        else:
            create_data = HouseholdRecipeCreate(
                household_id=self.household_id, recipe_id=recipe.id, **data.model_dump()
            )
            household_recipe_out = self.repos.household_recipes.create(create_data)

        return household_recipe_out.cast(HouseholdRecipeSummary)

    def set_food_on_hand(self, food_id: UUID4, on_hand: bool) -> IngredientFoodOut | None:
        """Adds a food to the household pantry, or removes it. Returns None if the food is not in the group."""
        return self.repos.ingredient_foods.set_on_hand(food_id, self.household_id, on_hand)

    def get_pantry_statuses(self) -> dict[UUID4, str]:
        """Returns {food_id: 'in_stock' | 'low'} for all pantry items in the household."""
        return self.repos.ingredient_foods.get_stock_statuses(self.household_id)

    def add_pantry_food(self, name: str, *, can_create: bool) -> IngredientFoodOut | None:
        return self.repos.ingredient_foods.add_to_pantry(name, self.group_id, self.household_id, can_create=can_create)

    def set_food_stock_status(self, food_id: UUID4, stock_status: str) -> IngredientFoodOut | None:
        """Sets 3-state pantry status ('in_stock', 'low', 'out') for a food in the household."""
        return self.repos.ingredient_foods.set_stock_status(food_id, self.household_id, stock_status)

    def set_food_stock_statuses(self, statuses: dict[UUID4, str]) -> dict[UUID4, str]:
        """Sets the pantry status of many foods at once and returns their names. Changes nothing if one is missing."""
        return self.repos.ingredient_foods.set_stock_statuses(self.household_id, statuses)

    def set_want_to_try(self, recipe_slug: str | UUID, want_to_try: bool) -> HouseholdRecipeSummary:
        """Adds or removes a recipe from the household's persistent 'Want to Try Soon' queue."""
        now = datetime.now(UTC).replace(tzinfo=None) if want_to_try else None
        return self.set_household_recipe(
            recipe_slug,
            HouseholdRecipeUpdate(want_to_try=want_to_try, want_to_try_at=now),
        )

    def get_want_to_try(self) -> list[HouseholdRecipeSummary]:
        """Returns all recipes currently in the household's 'Want to Try Soon' queue."""
        all_hr = self.repos.household_recipes.get_all()
        return [hr.cast(HouseholdRecipeSummary) for hr in all_hr if hr.want_to_try]
