from datetime import UTC, datetime, timedelta

from fastapi.testclient import TestClient

from mealie.schema.meal_plan.new_meal import PlanEntryType
from mealie.schema.recipe.recipe import RecipeDraft, RecipeIngredient, RecipeStep
from mealie.schema.recipe.recipe_ingredient import IngredientFoodSave
from tests.utils.factories import random_string
from tests.utils.fixture_schemas import TestUser


def _create_food(user: TestUser, name: str | None = None):
    return user.repos.ingredient_foods.create(
        IngredientFoodSave(
            name=name or random_string(10),
            group_id=user.group_id,
            households_with_ingredient_food=[],
        )
    )


def _create_recipe(user: TestUser, name: str | None = None):
    return user.repos.recipes.create(
        RecipeDraft(
            name=name or f"Test Recipe {random_string(6)}",
            user_id=user.user_id,
            group_id=user.group_id,
            recipe_ingredient=[
                RecipeIngredient(quantity=2, note="2 chicken breasts"),
                RecipeIngredient(quantity=1, note="1 tbsp olive oil"),
            ],
            recipe_instructions=[
                RecipeStep(text="Season chicken and sear for 6 minutes."),
                RecipeStep(text="Rest and serve."),
            ],
        )
    )


def test_pantry_three_state_statuses(api_client: TestClient, unique_user: TestUser):
    food = _create_food(unique_user, "White Miso Paste")

    # Mark in_stock
    resp = api_client.put(
        f"/api/households/pantry/{food.id}/status",
        json={"status": "in_stock"},
        headers=unique_user.token,
    )
    assert resp.status_code == 200

    statuses_resp = api_client.get("/api/households/pantry/statuses", headers=unique_user.token)
    assert statuses_resp.status_code == 200
    assert statuses_resp.json()["statuses"][str(food.id)] == "in_stock"

    # Transition to low
    resp = api_client.put(
        f"/api/households/pantry/{food.id}/status",
        json={"status": "low"},
        headers=unique_user.token,
    )
    assert resp.status_code == 200
    statuses_resp = api_client.get("/api/households/pantry/statuses", headers=unique_user.token)
    assert statuses_resp.json()["statuses"][str(food.id)] == "low"

    # Transition to out (removes from pantry)
    resp = api_client.put(
        f"/api/households/pantry/{food.id}/status",
        json={"status": "out"},
        headers=unique_user.token,
    )
    assert resp.status_code == 200
    statuses_resp = api_client.get("/api/households/pantry/statuses", headers=unique_user.token)
    assert str(food.id) not in statuses_resp.json()["statuses"]


def test_want_to_try_queue(api_client: TestClient, unique_user: TestUser):
    recipe = _create_recipe(unique_user, "Miso Glazed Salmon")

    resp = api_client.put(
        f"/api/households/self/recipes/{recipe.slug}/want-to-try",
        headers=unique_user.token,
    )
    assert resp.status_code == 200
    assert resp.json()["wantToTry"] is True

    list_resp = api_client.get("/api/households/self/want-to-try", headers=unique_user.token)
    assert list_resp.status_code == 200
    recipe_ids = [r["recipeId"] for r in list_resp.json()]
    assert str(recipe.id) in recipe_ids

    del_resp = api_client.delete(
        f"/api/households/self/recipes/{recipe.slug}/want-to-try",
        headers=unique_user.token,
    )
    assert del_resp.status_code == 200
    assert del_resp.json()["wantToTry"] is False


def test_mealplan_mark_cooked_and_timeline_stats(api_client: TestClient, unique_user: TestUser):
    recipe = _create_recipe(unique_user, "Crispy Herb Skillet Chicken")

    # Add to Want to Try queue first
    api_client.put(
        f"/api/households/self/recipes/{recipe.slug}/want-to-try",
        headers=unique_user.token,
    )

    # Create a meal plan entry via API
    plan_resp = api_client.post(
        "/api/households/mealplans",
        json={
            "date": str(datetime.now(UTC).date()),
            "entryType": PlanEntryType.dinner.value,
            "recipeId": str(recipe.id),
        },
        headers=unique_user.token,
    )
    assert plan_resp.status_code == 201
    plan_entry_id = plan_resp.json()["id"]

    # Mark cooked with timeline event
    resp = api_client.post(
        f"/api/households/mealplans/{plan_entry_id}/cooked",
        json={
            "cooked": True,
            "createTimelineEvent": True,
            "note": "Turned out super crispy!",
            "rating": 5,
        },
        headers=unique_user.token,
    )
    assert resp.status_code == 200
    data = resp.json()
    assert data["cooked"] is True
    assert data["timelineEventId"] is not None

    # Verify want_to_try was automatically cleared
    wtt_resp = api_client.get("/api/households/self/want-to-try", headers=unique_user.token)
    assert all(r["recipeId"] != str(recipe.id) for r in wtt_resp.json())

    # Verify timeline stats endpoint
    stats_resp = api_client.get("/api/recipes/timeline/events/stats", headers=unique_user.token)
    assert stats_resp.status_code == 200
    stats = stats_resp.json()
    assert stats["mealsCookedYtd"] >= 1
    assert stats["currentStreakDays"] >= 1
    assert stats["estimatedSavedUsd"] > 0
    assert isinstance(stats["heatmap"], dict)
    assert any(r["slug"] == recipe.slug for r in stats["topRecipes"])


def test_ai_endpoints_fallback_without_provider(api_client: TestClient, unique_user: TestUser):
    recipe = _create_recipe(unique_user, "Weeknight Carbonara")

    # Chat
    chat_resp = api_client.post(
        "/api/ai/chat",
        json={
            "message": "What can I cook tonight?",
            "screenContext": {"routeName": "recipes", "recipeSlug": recipe.slug},
        },
        headers=unique_user.token,
    )
    assert chat_resp.status_code == 200
    assert chat_resp.json()["reply"]

    # Compute nutrition & cost
    nut_resp = api_client.post(
        f"/api/ai/recipes/{recipe.slug}/compute-nutrition",
        headers=unique_user.token,
    )
    assert nut_resp.status_code == 200
    nut = nut_resp.json()
    assert nut["estimatedTotalCostUsd"] > 0
    assert nut["estimatedCostPerServingUsd"] > 0

    # Twist recipe
    twist_resp = api_client.post(
        f"/api/ai/recipes/{recipe.slug}/twist",
        json={"prompt": "Make it vegetarian"},
        headers=unique_user.token,
    )
    assert twist_resp.status_code == 200
    assert twist_resp.json()["suggestedTitle"]

    # Organize recipe
    org_resp = api_client.post(
        f"/api/ai/recipes/{recipe.slug}/organize",
        headers=unique_user.token,
    )
    assert org_resp.status_code == 200
    assert isinstance(org_resp.json()["fixes"], list)

    # Smart fill meal plan
    sf_resp = api_client.post(
        "/api/ai/mealplan/smart-fill",
        params={
            "start_date": str(datetime.now(UTC).date()),
            "end_date": str(datetime.now(UTC).date() + timedelta(days=6)),
        },
        headers=unique_user.token,
    )
    assert sf_resp.status_code == 200
    assert len(sf_resp.json()["suggestions"]) >= 1
