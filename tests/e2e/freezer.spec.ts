import { expect, test } from "@playwright/test";

for (const width of [1400, 400]) {
  test(`plan freezer pulls and buy fresh from a planned meal (${width}px)`, async ({ page }) => {
    await page.setViewportSize({ width, height: 950 });
    page.setDefaultTimeout(7500);
    const login = await page.request.post("/api/auth/token", {
      form: { username: "changeme@example.com", password: "MyPassword" },
    });
    expect(login.ok()).toBeTruthy();
    const headers = { Authorization: `Bearer ${(await login.json()).access_token}` };
    const suffix = `${width}-${Date.now()}`;
    const foodName = `E2E chicken ${suffix}`;
    const mealName = `E2E freezer dinner ${suffix}`;
    const packageName = `E2E chicken breasts ${suffix}`;
    const shrimpName = `E2E shrimp ${suffix}`;
    const listName = `E2E groceries ${suffix}`;
    const day = "2030-12-12";
    const pullDay = "2030-12-11";
    let recipeSlug: string | undefined;
    let foodId: string | undefined;
    let mealId: number | undefined;
    let listId: string | undefined;

    try {
      const foodResponse = await page.request.post("/api/foods", { data: { name: foodName }, headers });
      expect(foodResponse.ok()).toBeTruthy();
      const food = await foodResponse.json();
      foodId = food.id;
      const recipeResponse = await page.request.post("/api/recipes", { data: { name: mealName }, headers });
      expect(recipeResponse.ok()).toBeTruthy();
      recipeSlug = await recipeResponse.json();
      const recipe = await page.request.patch(`/api/recipes/${recipeSlug}`, {
        data: { recipeIngredient: [{ food, quantity: 2 }] },
        headers,
      });
      expect(recipe.ok()).toBeTruthy();
      const plan = await page.request.post("/api/households/mealplans", {
        data: { date: day, entryType: "dinner", recipeId: (await recipe.json()).id },
        headers,
      });
      expect(plan.ok()).toBeTruthy();
      mealId = (await plan.json()).id;
      const list = await page.request.post("/api/households/shopping/lists", { data: { name: listName }, headers });
      expect(list.ok()).toBeTruthy();
      listId = (await list.json()).id;

      await page.goto("/household/freezer");
      await page.getByRole("button", { name: "Add to freezer" }).click();
      await page.getByLabel("Item name").fill(packageName);
      await page.getByLabel("Recipe food", { exact: true }).fill(foodName);
      await page.getByRole("option", { name: foodName }).click();
      await page.getByLabel("Package amount").fill("1 lb");
      await page.getByLabel("Freezer location", { exact: true }).last().fill("Secondary chest");
      await page.getByLabel("Package amount").click();
      await page.getByRole("button", { name: "Save", exact: true }).click();
      await expect(page.getByText(packageName, { exact: true })).toBeVisible();
      const packageRow = page.locator(".v-list-item").filter({ hasText: packageName });
      await expect(packageRow.getByText("Secondary chest · 1 lb")).toBeVisible();
      const shrimp = await page.request.post("/api/households/freezer", {
        headers,
        data: { name: shrimpName, location: "Main chest" },
      });
      expect(shrimp.ok()).toBeTruthy();

      await page.goto(`/household/mealplan/planner/view?view=day&date=${day}`);
      await page.getByRole("button", { name: "Freezer & shopping" }).click();
      await page.locator(".v-select").filter({ hasText: "Planned meal" }).click();
      await page.getByRole("option", { name: new RegExp(mealName) }).click();
      await page.getByRole("button", { name: "Use freezer" }).click();
      await page.locator(".v-select").filter({ hasText: "Thawing guideline" }).click();
      await page.getByRole("option", { name: /Steak, small packs of chicken/ }).click();
      await expect(page.getByLabel("Days before cooking")).toHaveValue("1");
      await page.getByRole("button", { name: "Save", exact: true }).click();
      await expect(page.getByRole("button", { name: "Edit pull plan" })).toBeVisible();

      await page.getByRole("button", { name: "Buy fresh" }).click();
      await page.locator(".v-select").filter({ hasText: "Shopping List" }).click();
      await page.getByRole("option", { name: listName }).click();
      await page.getByRole("dialog").last().getByRole("button", { name: "Add", exact: true }).click();
      await expect(page.getByRole("button", { name: "Added to shopping list" })).toBeVisible();
      const bought = await page.request.get(`/api/households/shopping/lists/${listId}`, { headers });
      expect((await bought.json()).listItems).toEqual(expect.arrayContaining([
        expect.objectContaining({ foodId, quantity: 2 }),
      ]));

      await page.getByLabel("Choose a freezer item by name").fill(shrimpName);
      await page.getByRole("option", { name: new RegExp(shrimpName) }).click();
      await page.locator(".v-select").filter({ hasText: "Thawing guideline" }).click();
      await page.getByRole("option", { name: /Cook from frozen/ }).click();
      await expect(page.getByLabel("Days before cooking")).toHaveValue("0");
      await expect(page.getByText(/Take out to cook on/)).toBeVisible();
      await page.getByRole("button", { name: "Save", exact: true }).click();
      await expect(page.getByRole("button", { name: "Save", exact: true })).toBeHidden();

      await page.goto(`/household/mealplan/planner/view?view=day&date=${pullDay}`);
      await expect(page.getByText("Freezer pulls")).toBeVisible();
      await page.getByRole("link", { name: packageName }).click();
      await packageRow.getByRole("button", { name: "Mark as taken out" }).click();
      await page.getByRole("dialog").getByRole("button", { name: "Mark as taken out" }).click();
      await expect(packageRow).toHaveCount(0);
    }
    finally {
      const response = await page.request.get("/api/households/freezer", { headers });
      if (response.ok()) {
        const items = await response.json() as { name: string; id: string }[];
        for (const item of items.filter(item => item.name === packageName || item.name === shrimpName)) {
          await page.request.delete(`/api/households/freezer/${item.id}`, { headers });
        }
      }
      if (mealId) await page.request.delete(`/api/households/mealplans/${mealId}`, { headers });
      if (listId) await page.request.delete(`/api/households/shopping/lists/${listId}`, { headers });
      if (recipeSlug) await page.request.delete(`/api/recipes/${recipeSlug}`, { headers });
      if (foodId) await page.request.delete(`/api/foods/${foodId}`, { headers });
    }
  });
}
