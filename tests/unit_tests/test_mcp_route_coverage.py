"""Keep the MCP tools level with what a user can do in the web app.

Every user-facing route under the prefixes below must name the MCP tool that does the same thing, or say why
there is none. A new route fails this test until someone decides, so MCP access cannot fall behind unnoticed.
"""

from fastapi.testclient import TestClient

from mealie.mcp.tools import TOOL_SCOPES

PREFIXES = (
    "/api/recipes",
    "/api/organizers",
    "/api/foods",
    "/api/units",
    "/api/parser",
    "/api/comments",
    "/api/groups/labels",
    "/api/households/mealplans",
    "/api/households/shopping",
    "/api/households/freezer",
    "/api/households/pantry",
    "/api/households/cookbooks",
    "/api/households/self/recipes",
    "/api/households/self/want-to-try",
)

# A tool name, or "gap: ..." for something a user can do that MCP cannot yet, or "skip: ..." for a route that
# has no place in an MCP client.
COVERAGE: dict[str, str] = {
    # Recipes
    "GET /api/recipes": "search_recipes",
    "POST /api/recipes": "create_recipe",
    "PUT /api/recipes": "update_recipes",
    "PATCH /api/recipes": "update_recipes",
    "GET /api/recipes/{slug}": "get_recipe",
    "PUT /api/recipes/{slug}": "update_recipe",
    "PATCH /api/recipes/{slug}": "update_recipe",
    "DELETE /api/recipes/{slug}": "delete_recipes",
    "POST /api/recipes/{slug}/duplicate": "duplicate_recipe",
    "PATCH /api/recipes/{slug}/last-made": "set_recipe_last_made",
    "POST /api/recipes/{slug}/image": "set_recipe_image_from_url",
    "PUT /api/recipes/{slug}/image": "create_recipe_image_upload",
    "DELETE /api/recipes/{slug}/image": "gap: remove a recipe's image",
    "POST /api/recipes/{slug}/assets": "gap: attach a file to a recipe",
    "POST /api/recipes/{slug}/assets/url": "gap: attach a file to a recipe from a URL",
    "GET /api/recipes/{slug}/comments": "gap: read a recipe's comments",
    "GET /api/recipes/{slug}/exports": "skip: file download for a browser",
    "GET /api/recipes/{slug}/exports/pdf": "skip: file download for a browser",
    "GET /api/recipes/exports": "skip: lists export formats for the download menu",
    "GET /api/recipes/suggestions": "gap: suggest recipes from foods on hand",
    "POST /api/recipes/test-scrape-url": "skip: debugging aid for the import page",
    "POST /api/recipes/create/url": "import_recipe_from_url",
    "POST /api/recipes/create/url/stream": "import_recipe_from_url",
    "POST /api/recipes/create/url/bulk": "import_recipe_from_url",
    "POST /api/recipes/create/html-or-json": "create_recipe",
    "POST /api/recipes/create/html-or-json/stream": "create_recipe",
    "POST /api/recipes/create/ai": "create_recipe",
    "POST /api/recipes/create/ai/stream": "create_recipe",
    "POST /api/recipes/create/zip": "skip: file upload of a Mealie export",
    "POST /api/recipes/bulk-actions/tag": "update_recipes",
    "POST /api/recipes/bulk-actions/categorize": "update_recipes",
    "POST /api/recipes/bulk-actions/settings": "update_recipes",
    "POST /api/recipes/bulk-actions/delete": "delete_recipes",
    "POST /api/recipes/bulk-actions/export": "skip: file download for a browser",
    "GET /api/recipes/bulk-actions/export": "skip: file download for a browser",
    "DELETE /api/recipes/bulk-actions/export/purge": "skip: file download for a browser",
    "GET /api/recipes/bulk-actions/export/{export_id}/download": "skip: file download for a browser",
    "GET /api/recipes/shared/{token_id}": "skip: public share link",
    "GET /api/recipes/shared/{token_id}/zip": "skip: public share link",
    "GET /api/recipes/timeline/events": "gap: read a recipe's timeline",
    "POST /api/recipes/timeline/events": "gap: add a timeline entry other than a cook note",
    "GET /api/recipes/timeline/events/stats": "gap: read a recipe's timeline",
    "GET /api/recipes/timeline/events/{item_id}": "gap: read a recipe's timeline",
    "PUT /api/recipes/timeline/events/{item_id}": "gap: change a timeline entry",
    "DELETE /api/recipes/timeline/events/{item_id}": "gap: delete a timeline entry",
    "PUT /api/recipes/timeline/events/{item_id}/image": "gap: add a photo to a timeline entry",
    # Comments
    "GET /api/comments": "gap: read recipe comments",
    "POST /api/comments": "gap: comment on a recipe",
    "GET /api/comments/{item_id}": "gap: read recipe comments",
    "PUT /api/comments/{item_id}": "gap: edit a comment",
    "DELETE /api/comments/{item_id}": "gap: delete a comment",
    # Tags, categories, and tools
    **{
        f"{method} /api/organizers/{kind}{suffix}": tool
        for kind, slug in (("tags", "tag_slug"), ("categories", "category_slug"), ("tools", "tool_slug"))
        for method, suffix, tool in (
            ("GET", "", "list_recipe_organizers"),
            ("POST", "", "update_recipe"),
            ("GET", "/empty", "gap: list unused tags, categories, and tools"),
            ("POST", "/merge", "gap: merge tags, categories, or tools"),
            ("GET", f"/slug/{{{slug}}}", "list_recipe_organizers"),
            ("GET", "/{item_id}", "list_recipe_organizers"),
            ("PUT", "/{item_id}", "gap: rename a tag, category, or tool"),
            ("DELETE", "/{item_id}", "gap: delete a tag, category, or tool"),
        )
    },
    # Foods, units, and labels
    "GET /api/foods": "list_foods",
    "POST /api/foods": "update_recipe",
    "GET /api/foods/empty": "gap: list unused foods",
    "PUT /api/foods/merge": "gap: merge foods",
    "GET /api/foods/{item_id}": "list_foods",
    "PUT /api/foods/{item_id}": "gap: rename a food or change its aliases and label",
    "DELETE /api/foods/{item_id}": "gap: delete a food",
    "GET /api/units": "list_units",
    "POST /api/units": "update_recipe",
    "PUT /api/units/merge": "gap: merge units",
    "GET /api/units/{item_id}": "list_units",
    "PUT /api/units/{item_id}": "gap: rename a unit or change its abbreviation and aliases",
    "DELETE /api/units/{item_id}": "gap: delete a unit",
    "GET /api/groups/labels": "gap: list shopping labels",
    "POST /api/groups/labels": "gap: create a shopping label",
    "GET /api/groups/labels/empty": "gap: list unused shopping labels",
    "POST /api/groups/labels/merge": "gap: merge shopping labels",
    "GET /api/groups/labels/{item_id}": "gap: list shopping labels",
    "PUT /api/groups/labels/{item_id}": "gap: change a shopping label",
    "DELETE /api/groups/labels/{item_id}": "gap: delete a shopping label",
    "POST /api/parser/ingredient": "parse_ingredients",
    "POST /api/parser/ingredients": "parse_ingredients",
    # Meal plans
    "GET /api/households/mealplans": "list_meal_plan",
    "POST /api/households/mealplans": "add_meal_plan_entry",
    "GET /api/households/mealplans/today": "list_meal_plan",
    "GET /api/households/mealplans/{item_id}": "list_meal_plan",
    "PUT /api/households/mealplans/{item_id}": "update_meal_plan_entry",
    "DELETE /api/households/mealplans/{item_id}": "delete_meal_plan_entries",
    "POST /api/households/mealplans/{item_id}/cooked": "set_meal_plan_entry_cooked",
    "POST /api/households/mealplans/random": "gap: add a random recipe to the meal plan",
    "PUT /api/households/mealplans/reorder": "gap: reorder entries within a day",
    "GET /api/households/mealplans/ical": "skip: calendar feed settings",
    "POST /api/households/mealplans/ical": "skip: calendar feed settings",
    "DELETE /api/households/mealplans/ical": "skip: calendar feed settings",
    "GET /api/households/mealplans/ical/{token}": "skip: calendar feed for calendar apps",
    "GET /api/households/mealplans/rules": "gap: read meal plan rules",
    "POST /api/households/mealplans/rules": "gap: create a meal plan rule",
    "GET /api/households/mealplans/rules/{item_id}": "gap: read meal plan rules",
    "PUT /api/households/mealplans/rules/{item_id}": "gap: change a meal plan rule",
    "DELETE /api/households/mealplans/rules/{item_id}": "gap: delete a meal plan rule",
    # Shopping lists
    "GET /api/households/shopping/lists": "list_shopping_lists",
    "POST /api/households/shopping/lists": "create_shopping_list",
    "GET /api/households/shopping/lists/{item_id}": "get_shopping_list",
    "PUT /api/households/shopping/lists/{item_id}": "rename_shopping_list",
    "DELETE /api/households/shopping/lists/{item_id}": "delete_shopping_list",
    "PUT /api/households/shopping/lists/{item_id}/label-settings": "gap: order a list's label sections",
    "GET /api/households/shopping/lists/{item_id}/pantry": "list_pantry_items",
    "POST /api/households/shopping/lists/{item_id}/recipe": "add_recipes_to_shopping_list",
    "POST /api/households/shopping/lists/{item_id}/recipe/{recipe_id}": "add_recipes_to_shopping_list",
    "POST /api/households/shopping/lists/{item_id}/recipe/{recipe_id}/delete": (
        "gap: take a recipe's ingredients back off a list"
    ),
    "GET /api/households/shopping/items": "get_shopping_list",
    "GET /api/households/shopping/items/{item_id}": "get_shopping_list",
    "POST /api/households/shopping/items": "add_shopping_item",
    "POST /api/households/shopping/items/create-bulk": "add_shopping_items",
    "PUT /api/households/shopping/items": "update_shopping_items",
    "PUT /api/households/shopping/items/{item_id}": "update_shopping_item",
    "DELETE /api/households/shopping/items": "delete_shopping_items",
    "DELETE /api/households/shopping/items/{item_id}": "delete_shopping_item",
    # Freezer and pantry
    "GET /api/households/freezer": "list_freezer_items",
    "POST /api/households/freezer": "add_freezer_item",
    "GET /api/households/freezer/meal-options/{meal_plan_id}": "get_freezer_meal_options",
    "PUT /api/households/freezer/{item_id}": "update_freezer_item",
    "DELETE /api/households/freezer/{item_id}": "take_out_freezer_item",
    "PUT /api/households/freezer/{item_id}/schedule": "schedule_freezer_item",
    "GET /api/households/pantry/statuses": "list_pantry_items",
    "PUT /api/households/pantry/{food_id}/status": "set_pantry_stock_status",
    "PUT /api/households/pantry/{food_id}": "set_pantry_stock_status",
    "DELETE /api/households/pantry/{food_id}": "set_pantry_stock_status",
    "POST /api/households/pantry/foods": "gap: add a food to the pantry with its details",
    "GET /api/households/pantry/barcodes/{barcode}": "skip: barcode scanner in the app",
    # Cookbooks and household recipe state
    "GET /api/households/cookbooks": "gap: list cookbooks",
    "POST /api/households/cookbooks": "gap: create a cookbook",
    "PUT /api/households/cookbooks": "gap: reorder cookbooks",
    "GET /api/households/cookbooks/{item_id}": "gap: read a cookbook",
    "PUT /api/households/cookbooks/{item_id}": "gap: change a cookbook",
    "DELETE /api/households/cookbooks/{item_id}": "gap: delete a cookbook",
    "GET /api/households/cookbooks/{item_id}/pdf": "skip: file download for a browser",
    "GET /api/households/self/recipes/{recipe_slug}": "gap: read a recipe's household state (last made, want to try)",
    "PUT /api/households/self/recipes/{recipe_slug}/want-to-try": "set_recipes_want_to_try",
    "DELETE /api/households/self/recipes/{recipe_slug}/want-to-try": "set_recipes_want_to_try",
    "GET /api/households/self/want-to-try": "list_want_to_try",
}


def _routes(client: TestClient) -> set[str]:
    spec = client.get("/openapi.json").json()
    return {
        f"{method.upper()} {path}"
        for path, operations in spec["paths"].items()
        if path.startswith(PREFIXES)
        for method in operations
    }


def test_every_user_route_has_an_mcp_decision(api_client: TestClient) -> None:
    routes = _routes(api_client)
    undecided = sorted(routes - COVERAGE.keys())
    assert not undecided, (
        "These routes have no MCP decision. Add an MCP tool, or record the gap in COVERAGE: " + ", ".join(undecided)
    )
    assert not sorted(COVERAGE.keys() - routes), "COVERAGE names routes that no longer exist"


def test_coverage_names_real_tools() -> None:
    for route, decision in COVERAGE.items():
        if not decision.startswith(("gap: ", "skip: ")):
            assert decision in TOOL_SCOPES, f"{route} names {decision}, which is not an MCP tool"
