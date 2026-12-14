from typing import Annotated, Any

from pydantic import Field, StringConstraints

from mealie.schema._mealie.mealie_model import MealieModel, MealieOutModel

Barcode = Annotated[str, StringConstraints(pattern=r"^[0-9]{4,40}$")]
PantryFoodName = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=255)]


class PantryProductOut(MealieOutModel):
    barcode: Barcode
    name: PantryFoodName
    brands: str | None = None
    quantity: str | None = None
    details: dict[str, Any]
    source: str


class PantryFoodCreate(MealieModel):
    name: PantryFoodName = Field(pattern=r"^[^\x00]+$")
