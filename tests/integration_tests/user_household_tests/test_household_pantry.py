from fastapi.testclient import TestClient

from mealie.schema.household.group_shopping_list import (
    ShoppingListAddRecipeParamsBulk,
    ShoppingListOut,
)
from mealie.schema.recipe.recipe import RecipeDraft, RecipeOut
from mealie.schema.recipe.recipe_ingredient import IngredientFoodOut, IngredientFoodSave, RecipeIngredient
from tests import utils
from tests.utils import api_routes
from tests.utils.factories import random_string
from tests.utils.fixture_schemas import TestUser


def household_slug(user: TestUser) -> str:
    household = user.repos.households.get_by_slug_or_id(user.household_id)
    assert household
    return household.slug


def create_food(user: TestUser, households: list[str] | None = None) -> IngredientFoodOut:
    return user.repos.ingredient_foods.create(
        IngredientFoodSave(
            name=random_string(10),
            group_id=user.group_id,
            households_with_ingredient_food=households or [],
        )
    )


def create_recipe(user: TestUser, ingredients: list[RecipeIngredient]) -> RecipeOut:
    return user.repos.recipes.create(
        RecipeDraft(
            name=random_string(10),
            user_id=user.user_id,
            group_id=user.group_id,
            recipe_ingredient=ingredients,
        )
    )


def get_pantry_food_ids(api_client: TestClient, user: TestUser, list_id) -> dict[str, list[str]]:
    response = api_client.get(api_routes.households_shopping_lists_item_id_pantry(list_id), headers=user.token)
    return {item["food"]["id"]: item["recipeIds"] for item in utils.assert_deserialize(response, 200)}


def test_add_and_remove_pantry_food(api_client: TestClient, unique_user: TestUser):
    food = create_food(unique_user)
    slug = household_slug(unique_user)

    response = api_client.put(api_routes.households_pantry_food_id(food.id), headers=unique_user.token)
    assert utils.assert_deserialize(response, 200)["householdsWithIngredientFood"] == [slug]

    # adding the food again changes nothing
    response = api_client.put(api_routes.households_pantry_food_id(food.id), headers=unique_user.token)
    assert utils.assert_deserialize(response, 200)["householdsWithIngredientFood"] == [slug]

    response = api_client.delete(api_routes.households_pantry_food_id(food.id), headers=unique_user.token)
    assert utils.assert_deserialize(response, 200)["householdsWithIngredientFood"] == []

    response = api_client.delete(api_routes.households_pantry_food_id(food.id), headers=unique_user.token)
    assert utils.assert_deserialize(response, 200)["householdsWithIngredientFood"] == []


def test_pantry_changes_only_own_household(api_client: TestClient, unique_user: TestUser, h2_user: TestUser):
    other_slug = household_slug(h2_user)
    food = create_food(unique_user, households=[other_slug])

    response = api_client.put(api_routes.households_pantry_food_id(food.id), headers=unique_user.token)
    assert set(utils.assert_deserialize(response, 200)["householdsWithIngredientFood"]) == {
        other_slug,
        household_slug(unique_user),
    }

    response = api_client.delete(api_routes.households_pantry_food_id(food.id), headers=unique_user.token)
    assert utils.assert_deserialize(response, 200)["householdsWithIngredientFood"] == [other_slug]


def test_pantry_allows_user_without_permissions(api_client: TestClient, unprivileged_user: TestUser):
    food = create_food(unprivileged_user)

    response = api_client.put(api_routes.households_pantry_food_id(food.id), headers=unprivileged_user.token)
    assert utils.assert_deserialize(response, 200)["householdsWithIngredientFood"] == [
        household_slug(unprivileged_user)
    ]


def test_pantry_rejects_food_from_other_group(api_client: TestClient, unique_user: TestUser, g2_user: TestUser):
    foreign_food = create_food(g2_user)

    response = api_client.put(api_routes.households_pantry_food_id(foreign_food.id), headers=unique_user.token)
    assert response.status_code == 404

    response = api_client.delete(api_routes.households_pantry_food_id(foreign_food.id), headers=unique_user.token)
    assert response.status_code == 404

    food = g2_user.repos.ingredient_foods.get_one(foreign_food.id)
    assert food and food.households_with_ingredient_food == []


def test_shopping_list_pantry_items(
    api_client: TestClient, unique_user: TestUser, h2_user: TestUser, shopping_lists: list[ShoppingListOut]
):
    shopping_list = shopping_lists[0]
    slug = household_slug(unique_user)
    pantry_food = create_food(unique_user, households=[slug])
    sub_recipe_pantry_food = create_food(unique_user, households=[slug])
    other_household_pantry_food = create_food(unique_user, households=[household_slug(h2_user)])
    unused_pantry_food = create_food(unique_user, households=[slug])
    other_food = create_food(unique_user)

    sub_recipe = create_recipe(unique_user, [RecipeIngredient(food=sub_recipe_pantry_food, quantity=1)])
    recipe = create_recipe(
        unique_user,
        [
            RecipeIngredient(food=pantry_food, quantity=1),
            RecipeIngredient(food=other_household_pantry_food, quantity=1),
            RecipeIngredient(food=other_food, quantity=1),
            RecipeIngredient(referenced_recipe=sub_recipe, quantity=1),
        ],
    )

    assert get_pantry_food_ids(api_client, unique_user, shopping_list.id) == {}

    response = api_client.post(
        api_routes.households_shopping_lists_item_id_recipe(shopping_list.id),
        json=utils.jsonify([ShoppingListAddRecipeParamsBulk(recipe_id=recipe.id).model_dump()]),
        headers=unique_user.token,
    )
    assert response.status_code == 200

    pantry_items = get_pantry_food_ids(api_client, unique_user, shopping_list.id)
    assert pantry_items == {
        str(pantry_food.id): [str(recipe.id)],
        str(sub_recipe_pantry_food.id): [str(recipe.id)],
    }
    assert str(unused_pantry_food.id) not in pantry_items


def test_shopping_list_pantry_items_include_foods_on_list(
    api_client: TestClient, unique_user: TestUser, shopping_lists: list[ShoppingListOut]
):
    shopping_list = shopping_lists[0]
    pantry_food = create_food(unique_user, households=[household_slug(unique_user)])
    other_food = create_food(unique_user)
    recipe = create_recipe(
        unique_user,
        [RecipeIngredient(food=pantry_food, quantity=1), RecipeIngredient(food=other_food, quantity=1)],
    )

    response = api_client.post(
        api_routes.households_shopping_lists_item_id_recipe(shopping_list.id),
        json=utils.jsonify(
            [
                ShoppingListAddRecipeParamsBulk(
                    recipe_id=recipe.id, recipe_ingredients=recipe.recipe_ingredient
                ).model_dump()
            ]
        ),
        headers=unique_user.token,
    )
    assert response.status_code == 200

    assert get_pantry_food_ids(api_client, unique_user, shopping_list.id) == {str(pantry_food.id): [str(recipe.id)]}


def test_shopping_list_pantry_items_stay_when_items_are_checked(
    api_client: TestClient, unique_user: TestUser, shopping_lists: list[ShoppingListOut]
):
    shopping_list = shopping_lists[0]
    pantry_food = create_food(unique_user, households=[household_slug(unique_user)])
    other_food = create_food(unique_user)
    recipe = create_recipe(
        unique_user,
        [RecipeIngredient(food=pantry_food, quantity=1), RecipeIngredient(food=other_food, quantity=1)],
    )

    response = api_client.post(
        api_routes.households_shopping_lists_item_id_recipe(shopping_list.id),
        json=utils.jsonify([ShoppingListAddRecipeParamsBulk(recipe_id=recipe.id).model_dump()]),
        headers=unique_user.token,
    )
    assert response.status_code == 200

    response = api_client.get(api_routes.households_shopping_lists_item_id(shopping_list.id), headers=unique_user.token)
    items = utils.assert_deserialize(response, 200)["listItems"]
    assert len(items) == 1
    item = items[0]
    item["checked"] = True
    response = api_client.put(
        api_routes.households_shopping_items_item_id(item["id"]), json=item, headers=unique_user.token
    )
    assert response.status_code == 200

    # the list-level recipe reference is gone, but the checked item still has its reference
    response = api_client.get(api_routes.households_shopping_lists_item_id(shopping_list.id), headers=unique_user.token)
    assert utils.assert_deserialize(response, 200)["recipeReferences"] == []

    assert get_pantry_food_ids(api_client, unique_user, shopping_list.id) == {str(pantry_food.id): [str(recipe.id)]}


def test_shopping_list_pantry_items_rejects_list_of_other_household(
    api_client: TestClient, h2_user: TestUser, shopping_lists: list[ShoppingListOut]
):
    response = api_client.get(
        api_routes.households_shopping_lists_item_id_pantry(shopping_lists[0].id), headers=h2_user.token
    )
    assert response.status_code == 404
