from fastapi.testclient import TestClient

from mealie.schema.recipe.recipe import RecipeDraft
from mealie.schema.recipe.recipe_ingredient import IngredientFoodSave, RecipeIngredient
from tests import utils
from tests.utils import api_routes
from tests.utils.factories import random_string
from tests.utils.fixture_schemas import TestUser


def test_freezer_inventory_and_thaw_schedule(
    api_client: TestClient, unique_user: TestUser, h2_user: TestUser, g2_user: TestUser
) -> None:
    food = unique_user.repos.ingredient_foods.create(
        IngredientFoodSave(name=random_string(10), group_id=unique_user.group_id)
    )
    foreign_food = g2_user.repos.ingredient_foods.create(
        IngredientFoodSave(name=random_string(10), group_id=g2_user.group_id)
    )
    recipe = unique_user.repos.recipes.create(
        RecipeDraft(
            name=random_string(10),
            user_id=unique_user.user_id,
            group_id=unique_user.group_id,
            recipe_ingredient=[RecipeIngredient(food=food, quantity=2)],
        )
    )
    auth = unique_user.token

    def add_package(**data: str) -> dict:
        response = api_client.post(api_routes.households_freezer, headers=auth, json=data)
        return utils.assert_deserialize(response, 201)

    def plan(item: dict, expected_status: int = 200, **data: int | str) -> dict:
        response = api_client.put(api_routes.households_freezer_item_id_schedule(item["id"]), headers=auth, json=data)
        return utils.assert_deserialize(response, expected_status)

    chicken = add_package(
        name="Chicken breasts",
        amount="1 lb",
        location="Main chest",
        frozenOn="2026-11-15",
        foodId=str(food.id),
    )
    extra_chicken = add_package(name="Extra chicken", location="Secondary chest", foodId=str(food.id))
    shrimp = add_package(name="Shrimp", amount="1 bag", location="Secondary chest")
    assert chicken["frozenOn"] == "2026-11-15"
    assert shrimp["location"] == "Secondary chest"

    response = api_client.post(
        api_routes.households_freezer,
        headers=auth,
        json={"name": "Foreign food", "location": "Main chest", "foodId": str(foreign_food.id)},
    )
    assert response.status_code == 404

    meal = utils.assert_deserialize(
        api_client.post(
            api_routes.households_mealplans,
            headers=auth,
            json={"date": "2026-12-12", "recipeId": str(recipe.id), "recipeScale": 1.5},
        ),
        201,
    )
    options_url = api_routes.households_freezer_meal_options_meal_plan_id(meal["id"])
    options = utils.assert_deserialize(api_client.get(options_url, headers=auth), 200)
    assert options[0]["quantity"] == 3
    assert {item["id"] for item in options[0]["freezerItems"]} == {chicken["id"], extra_chicken["id"]}

    plan(chicken, 422, mealPlanId=meal["id"], thawDays=-1)
    plan(chicken, 422, mealPlanId=meal["id"], cookDate="2026-12-12", thawDays=1)
    scheduled = plan(chicken, mealPlanId=meal["id"], thawDays=1)
    assert scheduled["pullDate"] == "2026-12-11"
    assert scheduled["cookDate"] == "2026-12-12"
    assert plan(shrimp, thawDays=0, cookDate="2026-12-14")["pullDate"] == "2026-12-14"
    assert plan(shrimp)["pullDate"] is None

    other_auth = h2_user.token
    assert api_client.get(api_routes.households_freezer, headers=other_auth).json() == []
    assert api_client.get(options_url, headers=other_auth).status_code == 404
    assert (
        api_client.delete(api_routes.households_freezer_item_id(chicken["id"]), headers=other_auth).status_code == 404
    )
    assert (
        api_client.put(
            api_routes.households_freezer_item_id_schedule(chicken["id"]),
            headers=other_auth,
            json={"thawDays": 1, "cookDate": "2026-12-12"},
        ).status_code
        == 404
    )

    def find_chicken() -> dict:
        raw = utils.assert_deserialize(api_client.get(api_routes.households_freezer, headers=auth), 200)
        return next(item for item in raw if item["id"] == chicken["id"])

    meal_url = api_routes.households_mealplans_item_id(meal["id"])
    response = api_client.put(meal_url, headers=auth, json={**meal, "date": "2026-12-16"})
    assert response.status_code == 200, response.text
    assert find_chicken()["pullDate"] == "2026-12-15"

    chicken_url = api_routes.households_freezer_item_id(chicken["id"])
    updated = utils.assert_deserialize(
        api_client.put(
            chicken_url,
            headers=auth,
            json={"name": chicken["name"], "location": "Secondary chest", "foodId": str(food.id)},
        ),
        200,
    )
    assert updated["location"] == "Secondary chest"
    assert updated["pullDate"] == "2026-12-15"
    assert api_client.delete(meal_url, headers=auth).status_code == 200
    assert find_chicken()["pullDate"] is None
    assert find_chicken()["mealPlanId"] is None
    assert api_client.delete(chicken_url, headers=auth).status_code == 200
    assert api_client.delete(chicken_url, headers=auth).status_code == 404
