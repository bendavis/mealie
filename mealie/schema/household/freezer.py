from datetime import date
from typing import Annotated, Self

from pydantic import UUID4, ConfigDict, Field, StringConstraints, model_validator
from sqlalchemy.orm import selectinload
from sqlalchemy.orm.interfaces import LoaderOption

from mealie.db.models.household.freezer import FreezerItemModel
from mealie.db.models.household.mealplan import GroupMealPlan
from mealie.db.models.users import User
from mealie.schema._mealie.mealie_model import MealieModel, MealieOutModel


class FreezerItemCreate(MealieModel):
    name: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=150)]
    amount: Annotated[str, StringConstraints(strip_whitespace=True, max_length=80)] = ""
    location: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=80)]
    frozen_on: date | None = None
    food_id: UUID4 | None = None


class FreezerItemSave(FreezerItemCreate):
    group_id: UUID4
    household_id: UUID4


class FreezerItemOut(FreezerItemCreate, MealieOutModel):
    id: UUID4
    meal_plan_id: int | None
    cook_date: date | None
    pull_date: date | None
    thaw_days: int | None
    model_config = ConfigDict(from_attributes=True)

    @classmethod
    def loader_options(cls) -> list[LoaderOption]:
        return [
            selectinload(FreezerItemModel.meal).selectinload(GroupMealPlan.user).load_only(User.household_id),
        ]


class FreezerScheduleUpdate(MealieModel):
    cook_date: date | None = None
    meal_plan_id: Annotated[int, Field(gt=0)] | None = None
    thaw_days: Annotated[int, Field(ge=0, le=30)] | None = None

    @model_validator(mode="after")
    def validate_schedule(self) -> Self:
        has_date = self.cook_date is not None or self.meal_plan_id is not None
        if self.cook_date is not None and self.meal_plan_id is not None:
            raise ValueError("Choose a cook date or a meal plan entry")
        if has_date != (self.thaw_days is not None):
            raise ValueError("A thaw lead time and a cook date or meal are required together")
        if self.cook_date is not None and (self.cook_date - date.min).days < (self.thaw_days or 0):
            raise ValueError("Pull date is outside the supported date range")
        return self


class FreezerMealIngredientOut(MealieOutModel):
    name: str
    food_id: UUID4
    display: str
    quantity: float
    unit_id: UUID4 | None
    freezer_items: list[FreezerItemOut]
