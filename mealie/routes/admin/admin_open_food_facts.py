from fastapi import HTTPException

from mealie.routes._base import BaseAdminController, controller
from mealie.routes._base.routers import AdminAPIRouter
from mealie.schema.ai.open_food_facts import OpenFoodFactsSettingsOut, OpenFoodFactsSettingsUpdate
from mealie.services.household_services.open_food_facts import OpenFoodFactsError, OpenFoodFactsService

router = AdminAPIRouter(prefix="/open-food-facts", tags=["Admin: Open Food Facts"])


@controller(router)
class AdminOpenFoodFactsController(BaseAdminController):
    @router.get("", response_model=OpenFoodFactsSettingsOut)
    def get_open_food_facts_settings(self) -> OpenFoodFactsSettingsOut:
        return OpenFoodFactsSettingsOut(configured=OpenFoodFactsService.configured())

    @router.put("", response_model=OpenFoodFactsSettingsOut)
    async def update_open_food_facts_settings(self, data: OpenFoodFactsSettingsUpdate) -> OpenFoodFactsSettingsOut:
        credential = data.credential.get_secret_value()
        if not credential.strip() or len(credential) > 1024:
            raise HTTPException(400, "Enter a valid Open Food Facts credential.")
        try:
            await OpenFoodFactsService.connect(credential, use_password=data.credential_type == "password")
        except OpenFoodFactsError as exc:
            raise HTTPException(400, str(exc)) from exc
        return OpenFoodFactsSettingsOut(configured=True)

    @router.delete("", response_model=OpenFoodFactsSettingsOut)
    def disconnect_open_food_facts(self) -> OpenFoodFactsSettingsOut:
        OpenFoodFactsService.disconnect()
        return OpenFoodFactsSettingsOut(configured=False)
