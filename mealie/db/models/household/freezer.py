from datetime import date, timedelta
from typing import TYPE_CHECKING

from sqlalchemy import Date, ForeignKey, Integer, String, orm
from sqlalchemy.orm import Mapped, mapped_column

from .._model_base import BaseMixins, FilterableColumn, SqlAlchemyBase
from .._model_utils.auto_init import auto_init
from .._model_utils.guid import GUID
from .mealplan import GroupMealPlan

if TYPE_CHECKING:
    from ..recipe.ingredient import IngredientFoodModel
    from .household import Household


class FreezerItemModel(SqlAlchemyBase, BaseMixins):
    __tablename__ = "freezer_items"

    id: Mapped[GUID] = mapped_column(GUID, primary_key=True, default=GUID.generate)
    group_id: Mapped[GUID] = mapped_column(GUID, ForeignKey("groups.id", ondelete="CASCADE"), index=True)
    household_id: Mapped[GUID] = mapped_column(GUID, ForeignKey("households.id", ondelete="CASCADE"), index=True)
    household: Mapped[Household] = orm.relationship("Household", back_populates="freezer_items")
    name: FilterableColumn[str] = mapped_column(String(150))
    amount: Mapped[str] = mapped_column(String(80))
    location: Mapped[str] = mapped_column(String(80))
    frozen_on: Mapped[date | None] = mapped_column(Date)
    food_id: Mapped[GUID | None] = mapped_column(
        GUID, ForeignKey("ingredient_foods.id", ondelete="SET NULL"), index=True
    )
    food: Mapped[IngredientFoodModel | None] = orm.relationship("IngredientFoodModel", back_populates="freezer_items")
    meal_plan_id: Mapped[int | None] = mapped_column(
        Integer, ForeignKey("group_meal_plans.id", ondelete="SET NULL"), index=True
    )
    meal: Mapped[GroupMealPlan | None] = orm.relationship(back_populates="freezer_items")
    planned_date: Mapped[date | None] = mapped_column(Date)
    thaw_days: Mapped[int | None] = mapped_column(Integer)

    @property
    def cook_date(self) -> date | None:
        if self.meal_plan_id is None:
            return self.planned_date
        if (
            self.meal
            and self.meal.group_id == self.group_id
            and self.meal.household_id == self.household_id
            and self.meal.end_date is None
        ):
            return self.meal.date
        return None

    @property
    def pull_date(self) -> date | None:
        cook_date = self.cook_date
        if cook_date and self.thaw_days is not None and (cook_date - date.min).days >= self.thaw_days:
            return cook_date - timedelta(days=self.thaw_days)
        return None

    @auto_init()
    def __init__(self, **_: object) -> None:
        pass
