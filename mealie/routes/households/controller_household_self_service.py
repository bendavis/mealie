from functools import cached_property
from typing import Literal

from fastapi import Depends, HTTPException, status
from pydantic import UUID4

from mealie.core import exceptions
from mealie.routes._base.base_controllers import BaseUserController
from mealie.routes._base.controller import controller
from mealie.routes._base.permissions import Perm, require
from mealie.routes._base.routers import UserAPIRouter
from mealie.schema._mealie.mealie_model import MealieModel, MealieOutModel
from mealie.schema.household import HouseholdOut, HouseholdRecipeSummary
from mealie.schema.household.household_permissions import SetPermissions
from mealie.schema.household.household_preferences import HouseholdPreferencesOut, HouseholdPreferencesUpdate
from mealie.schema.household.household_statistics import HouseholdStatistics
from mealie.schema.household.pantry import Barcode, PantryFoodCreate, PantryProductOut
from mealie.schema.recipe.recipe_ingredient import IngredientFoodOut
from mealie.schema.response.pagination import PaginationBase, PaginationQuery
from mealie.schema.user.user import UserOut
from mealie.services.household_services.household_service import HouseholdService
from mealie.services.household_services.open_food_facts import (
    OpenFoodFactsError,
    OpenFoodFactsNotConfigured,
    OpenFoodFactsService,
)
from mealie.services.query_filter.builder import QueryFilterBuilder


class PantryStatusUpdate(MealieModel):
    status: Literal["in_stock", "low", "out"]


class PantryStatusesOut(MealieOutModel):
    statuses: dict[str, str] = {}


router = UserAPIRouter(prefix="/households", tags=["Households: Self Service"])


@controller(router)
class HouseholdSelfServiceController(BaseUserController):
    @cached_property
    def service(self) -> HouseholdService:
        return HouseholdService(self.group_id, self.household_id, self.repos)

    @router.get("/self", response_model=HouseholdOut)
    def get_logged_in_user_household(self):
        """Returns the Household Data for the Current User"""
        return self.household

    @router.get("/self/recipes/{recipe_slug}", response_model=HouseholdRecipeSummary)
    def get_household_recipe(self, recipe_slug: str):
        """Returns recipe data for the current household"""
        response = self.service.get_household_recipe(recipe_slug)
        if not response:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="Recipe not found")

        return response

    @router.get("/members", response_model=PaginationBase[UserOut], dependencies=[require(Perm.GROUP_MANAGE)])
    def get_household_members(self, q: PaginationQuery = Depends()):
        """Returns all users belonging to the current household"""
        q.query_filter = QueryFilterBuilder.combine_filters(q.query_filter, f"household_id={self.household_id}")

        response = self.repos.users.page_all(q, override=UserOut)

        response.set_pagination_guides(router.url_path_for("get_household_members"), q.model_dump())
        return response

    @router.get("/preferences", response_model=HouseholdPreferencesOut)
    def get_household_preferences(self):
        return self.household.preferences

    @router.put("/preferences", response_model=HouseholdPreferencesOut, dependencies=[require(Perm.HOUSEHOLD_MANAGE)])
    def update_household_preferences(self, new_pref: HouseholdPreferencesUpdate):
        return self.repos.household_preferences.update(self.household_id, new_pref)

    @router.put("/permissions", response_model=UserOut, dependencies=[require(Perm.GROUP_MANAGE)])
    def set_member_permissions(self, permissions: SetPermissions):
        target_user = self.repos.users.get_one(permissions.user_id)

        if not target_user:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="User not found")

        if target_user.group_id != self.group_id:
            raise HTTPException(status.HTTP_403_FORBIDDEN, detail="User is not a member of this group")

        if target_user.household_id != self.household_id:
            raise HTTPException(status.HTTP_403_FORBIDDEN, detail="User is not a member of this household")

        if target_user.id == self.user.id:
            raise HTTPException(status.HTTP_403_FORBIDDEN, detail="User is not allowed to change their own permissions")

        target_user.can_invite = permissions.can_invite
        target_user.can_manage = permissions.can_manage
        target_user.can_manage_household = permissions.can_manage_household
        target_user.can_organize = permissions.can_organize

        return self.repos.users.update(permissions.user_id, target_user)

    @router.get("/statistics", response_model=HouseholdStatistics)
    def get_statistics(self):
        return self.service.calculate_statistics()

    @router.get("/pantry/statuses", response_model=PantryStatusesOut)
    def get_pantry_statuses(self):
        """Returns 3-state pantry statuses ('in_stock' | 'low') for foods in the household pantry"""
        raw = self.service.get_pantry_statuses()
        return PantryStatusesOut(statuses={str(k): v for k, v in raw.items()})

    @router.get("/pantry/barcodes/{barcode}", response_model=PantryProductOut)
    async def lookup_pantry_barcode(self, barcode: Barcode) -> PantryProductOut:
        """Find a packaged food by its barcode in Open Food Facts."""
        try:
            product = await OpenFoodFactsService.lookup_barcode(barcode)
        except OpenFoodFactsNotConfigured as exc:
            raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, str(exc)) from exc
        except OpenFoodFactsError as exc:
            raise HTTPException(status.HTTP_502_BAD_GATEWAY, str(exc)) from exc
        if product is None:
            raise HTTPException(status.HTTP_404_NOT_FOUND, "No named product found for this barcode.")
        return product

    @router.post("/pantry/foods", response_model=IngredientFoodOut)
    def add_pantry_food(self, data: PantryFoodCreate) -> IngredientFoodOut:
        """Mark a named food as in stock in the current household."""
        food = self.service.add_pantry_food(data.name, can_create=self.user.can_organize)
        if food is None:
            raise HTTPException(status.HTTP_403_FORBIDDEN, "You need permission to create new foods in this group.")
        return food

    @router.put("/pantry/{food_id}/status", response_model=IngredientFoodOut)
    def set_food_pantry_status(self, food_id: UUID4, payload: PantryStatusUpdate):
        """Sets 3-state pantry status ('in_stock', 'low', 'out') for a food"""
        food = self.service.set_food_stock_status(food_id, payload.status)
        if food is None:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="Food not found")
        return food

    @router.get("/self/want-to-try", response_model=list[HouseholdRecipeSummary])
    def get_want_to_try_recipes(self):
        """Returns recipes in the household's persistent 'Want to Try Soon' queue"""
        return self.service.get_want_to_try()

    @router.put("/self/recipes/{recipe_slug}/want-to-try", response_model=HouseholdRecipeSummary)
    def add_recipe_want_to_try(self, recipe_slug: str):
        """Adds a recipe to the household's 'Want to Try Soon' queue"""
        try:
            return self.service.set_want_to_try(recipe_slug, True)
        except exceptions.NoEntryFound as e:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="Recipe not found") from e

    @router.delete("/self/recipes/{recipe_slug}/want-to-try", response_model=HouseholdRecipeSummary)
    def remove_recipe_want_to_try(self, recipe_slug: str):
        """Removes a recipe from the household's 'Want to Try Soon' queue"""
        try:
            return self.service.set_want_to_try(recipe_slug, False)
        except exceptions.NoEntryFound as e:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="Recipe not found") from e

    @router.put("/pantry/{food_id}", response_model=IngredientFoodOut)
    def add_food_to_pantry(self, food_id: UUID4):
        """Marks a food as on hand for the current household"""
        return self._set_food_on_hand(food_id, True)

    @router.delete("/pantry/{food_id}", response_model=IngredientFoodOut)
    def remove_food_from_pantry(self, food_id: UUID4):
        """Removes the on hand mark of the current household from a food"""
        return self._set_food_on_hand(food_id, False)

    def _set_food_on_hand(self, food_id: UUID4, on_hand: bool) -> IngredientFoodOut:
        food = self.service.set_food_on_hand(food_id, on_hand)
        if food is None:
            raise HTTPException(status.HTTP_404_NOT_FOUND, detail="Food not found")

        return food
