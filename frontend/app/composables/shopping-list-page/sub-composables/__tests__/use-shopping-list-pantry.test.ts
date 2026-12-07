import { describe, expect, test, vi } from "vitest";
import { nextTick, ref } from "vue";
import { getListRecipeKey, getPantryCheckItems, useShoppingListPantry } from "../use-shopping-list-pantry";
import type { ShoppingListOut, ShoppingListPantryItemOut } from "~/lib/api/types/household";
import { makeIngredientFood, makeShoppingList, makeShoppingListItem } from "~/tests/factories";

const getPantryItems = vi.fn();

vi.mock("~/composables/api", () => ({
  useUserApi: () => ({
    shopping: { lists: { getPantryItems } },
  }),
}));

function recipeRef(recipeId: string) {
  return { id: `ref-${recipeId}`, shoppingListId: "list", recipeId, recipeQuantity: 1, recipe: {} as never };
}

function itemRecipeRef(recipeId: string) {
  return { id: `item-ref-${recipeId}`, shoppingListItemId: "item", recipeId, recipeQuantity: 1, recipeScale: 1, recipeNote: null };
}

function pantryItem(foodId: string, recipeIds: string[] = ["r1"]): ShoppingListPantryItemOut {
  return { food: makeIngredientFood({ id: foodId, name: foodId }), recipeIds };
}

describe("getListRecipeKey", () => {
  test("is empty without a list or recipes", () => {
    expect(getListRecipeKey(null)).toBe("");
    expect(getListRecipeKey(makeShoppingList({ recipeReferences: [], listItems: [] }))).toBe("");
  });

  test("joins list and item recipe ids, sorted and without duplicates", () => {
    const list = makeShoppingList({
      recipeReferences: [recipeRef("b"), recipeRef("a")],
      listItems: [
        makeShoppingListItem({ id: "1", recipeReferences: [itemRecipeRef("a")] }),
        makeShoppingListItem({ id: "2", checked: true, recipeReferences: [itemRecipeRef("c")] }),
      ],
    });

    expect(getListRecipeKey(list)).toBe("a,b,c");
  });
});

describe("getPantryCheckItems", () => {
  test("leaves out foods that are on the list, checked or not", () => {
    const items = [pantryItem("salt"), pantryItem("pepper"), pantryItem("soy")];
    const listItems = [
      makeShoppingListItem({ id: "1", foodId: "salt" }),
      makeShoppingListItem({ id: "2", foodId: "soy", checked: true }),
      makeShoppingListItem({ id: "3", foodId: null, note: "pepper" }),
    ];

    expect(getPantryCheckItems(items, listItems).map(item => item.food.id)).toEqual(["pepper"]);
  });
});

describe("useShoppingListPantry", () => {
  test("fetches when the recipes change, not when the list object is replaced", async () => {
    getPantryItems.mockReset().mockResolvedValue({ data: [pantryItem("salt"), pantryItem("pepper")] });
    const shoppingList = ref<ShoppingListOut | null>(makeShoppingList({ id: "list", recipeReferences: [recipeRef("a")], listItems: [] }));

    const { pantryCheckItems } = useShoppingListPantry(shoppingList);
    await vi.waitFor(() => expect(pantryCheckItems.value).toHaveLength(2));
    expect(getPantryItems).toHaveBeenCalledTimes(1);
    expect(getPantryItems).toHaveBeenCalledWith("list");

    // a poll gives a new object with the same recipes, and an item for salt
    shoppingList.value = makeShoppingList({
      id: "list",
      recipeReferences: [recipeRef("a")],
      listItems: [makeShoppingListItem({ id: "1", foodId: "salt" })],
    });
    await nextTick();
    expect(getPantryItems).toHaveBeenCalledTimes(1);
    expect(pantryCheckItems.value.map(item => item.food.id)).toEqual(["pepper"]);

    shoppingList.value = makeShoppingList({ id: "list", recipeReferences: [recipeRef("a"), recipeRef("b")], listItems: [] });
    await vi.waitFor(() => expect(getPantryItems).toHaveBeenCalledTimes(2));
  });

  test("clears the items without a request when no recipes are left", async () => {
    getPantryItems.mockReset().mockResolvedValue({ data: [pantryItem("salt")] });
    const shoppingList = ref<ShoppingListOut | null>(makeShoppingList({ id: "list", recipeReferences: [recipeRef("a")], listItems: [] }));

    const { pantryCheckItems } = useShoppingListPantry(shoppingList);
    await vi.waitFor(() => expect(pantryCheckItems.value).toHaveLength(1));

    shoppingList.value = makeShoppingList({ id: "list", recipeReferences: [], listItems: [] });
    await vi.waitFor(() => expect(pantryCheckItems.value).toHaveLength(0));
    expect(getPantryItems).toHaveBeenCalledTimes(1);
  });

  test("keeps the last result if a request fails", async () => {
    getPantryItems.mockReset().mockResolvedValueOnce({ data: [pantryItem("salt")] }).mockResolvedValueOnce({ data: null });
    const shoppingList = ref<ShoppingListOut | null>(makeShoppingList({ id: "list", recipeReferences: [recipeRef("a")], listItems: [] }));

    const { pantryCheckItems, refreshPantryItems } = useShoppingListPantry(shoppingList);
    await vi.waitFor(() => expect(pantryCheckItems.value).toHaveLength(1));

    await refreshPantryItems();
    expect(pantryCheckItems.value).toHaveLength(1);
  });
});
