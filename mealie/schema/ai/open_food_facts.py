from typing import Literal

from pydantic import SecretStr

from mealie.schema._mealie.mealie_model import MealieModel, MealieOutModel


class OpenFoodFactsSettingsUpdate(MealieModel):
    credential: SecretStr
    credential_type: Literal["password", "access_token"] = "password"


class OpenFoodFactsSettingsOut(MealieOutModel):
    configured: bool
