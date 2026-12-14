from functools import cached_property

from fastapi import HTTPException
from pydantic import UUID4
from sqlalchemy.exc import NoResultFound

from mealie.core.exceptions import NoEntryFound
from mealie.routes._base.base_controllers import BaseUserController
from mealie.routes._base.controller import controller
from mealie.routes._base.routers import UserAPIRouter
from mealie.schema.household.freezer import (
    FreezerItemCreate,
    FreezerItemOut,
    FreezerMealIngredientOut,
    FreezerScheduleUpdate,
)
from mealie.services.household_services.freezer import FreezerService

router = UserAPIRouter(prefix="/households/freezer", tags=["Households: Freezer"])


@controller(router)
class FreezerController(BaseUserController):
    @cached_property
    def service(self) -> FreezerService:
        return FreezerService(self.repos, self.group_id, self.household_id)

    @router.get("")
    def list_freezer_items(self) -> list[FreezerItemOut]:
        return self.service.list_items()

    @router.post("", status_code=201)
    def add_freezer_item(self, data: FreezerItemCreate) -> FreezerItemOut:
        try:
            return self.service.add_item(data)
        except NoEntryFound as exc:
            raise HTTPException(404, str(exc)) from exc

    @router.put("/{item_id}")
    def update_freezer_item(self, item_id: UUID4, data: FreezerItemCreate) -> FreezerItemOut:
        try:
            return self.service.update_item(item_id, data)
        except NoEntryFound as exc:
            raise HTTPException(404, str(exc)) from exc
        except NoResultFound as exc:
            raise HTTPException(404, "Freezer item not found") from exc

    @router.delete("/{item_id}")
    def take_out_freezer_item(self, item_id: UUID4) -> FreezerItemOut:
        try:
            return self.service.take_out(item_id)
        except NoEntryFound as exc:
            raise HTTPException(404, str(exc)) from exc
        except NoResultFound as exc:
            raise HTTPException(404, "Freezer item not found") from exc

    @router.put("/{item_id}/schedule")
    def schedule_freezer_item(self, item_id: UUID4, plan: FreezerScheduleUpdate) -> FreezerItemOut:
        try:
            return self.service.schedule(item_id, plan)
        except NoEntryFound as exc:
            raise HTTPException(404, str(exc)) from exc
        except NoResultFound as exc:
            raise HTTPException(404, "Freezer item not found") from exc
        except ValueError as exc:
            raise HTTPException(422, str(exc)) from exc

    @router.get("/meal-options/{meal_plan_id}")
    def get_freezer_meal_options(self, meal_plan_id: int) -> list[FreezerMealIngredientOut]:
        try:
            return self.service.meal_options(meal_plan_id)
        except NoEntryFound as exc:
            raise HTTPException(404, str(exc)) from exc
