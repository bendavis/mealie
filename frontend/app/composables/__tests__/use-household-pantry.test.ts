import { beforeEach, describe, expect, test, vi } from "vitest";
import { ref } from "vue";
import type { IngredientFoodOut } from "~/lib/api/types/recipe";
import { makeIngredientFood } from "~/tests/factories";

const { addFoodToPantry, removeFoodFromPantry, foodStore } = await vi.hoisted(async () => {
  const { ref } = await import("vue");
  return {
    addFoodToPantry: vi.fn(),
    removeFoodFromPantry: vi.fn(),
    foodStore: ref<IngredientFoodOut[]>([]),
  };
});

vi.mock("~/composables/api", () => ({
  useUserApi: () => ({ households: { addFoodToPantry, removeFoodFromPantry } }),
}));
vi.mock("~/composables/store", () => ({
  useFoodStore: () => ({ store: foodStore, actions: {} }),
  replaceFoodInStore: (food: IngredientFoodOut) => {
    const index = foodStore.value.findIndex(f => f.id === food.id);
    if (index !== -1) {
      foodStore.value.splice(index, 1, food);
    }
  },
}));

const { isFoodInPantry, sortFoodsByName, useHouseholdPantry } = await import("../use-household-pantry");

beforeEach(() => {
  vi.stubGlobal("useMealieAuth", () => ({ user: ref({ householdSlug: "family" }) }));
  addFoodToPantry.mockReset();
  removeFoodFromPantry.mockReset();
});

describe("isFoodInPantry", () => {
  test("checks the household slug on the food", () => {
    const food = makeIngredientFood({ householdsWithIngredientFood: ["family", "other"] });
    expect(isFoodInPantry(food, "family")).toBe(true);
    expect(isFoodInPantry(food, "third")).toBe(false);
    expect(isFoodInPantry(null, "family")).toBe(false);
    expect(isFoodInPantry(food, "")).toBe(false);
  });
});

describe("sortFoodsByName", () => {
  test("sorts by name without case", () => {
    const foods = [makeIngredientFood({ name: "salt" }), makeIngredientFood({ name: "Black Pepper" })];
    expect(sortFoodsByName(foods).map(food => food.name)).toEqual(["Black Pepper", "salt"]);
  });
});

describe("useHouseholdPantry", () => {
  test("lists the foods of the current household, sorted by name", () => {
    foodStore.value = [
      makeIngredientFood({ id: "1", name: "Salt", householdsWithIngredientFood: ["family"] }),
      makeIngredientFood({ id: "2", name: "Flour", householdsWithIngredientFood: ["other"] }),
      makeIngredientFood({ id: "3", name: "Pepper", householdsWithIngredientFood: ["family"] }),
    ];

    const { pantryFoods } = useHouseholdPantry();
    expect(pantryFoods.value.map(food => food.name)).toEqual(["Pepper", "Salt"]);
  });

  test("writes the updated food back into the food store", async () => {
    const food = makeIngredientFood({ id: "1", name: "Salt", householdsWithIngredientFood: [] });
    foodStore.value = [food];
    const updated = { ...food, householdsWithIngredientFood: ["family"] };
    addFoodToPantry.mockResolvedValue({ data: updated });

    const { setInPantry, pantryFoods, isInPantry } = useHouseholdPantry();
    expect(await setInPantry(food, true)).toEqual(updated);
    expect(addFoodToPantry).toHaveBeenCalledWith("1");
    expect(isInPantry(foodStore.value[0])).toBe(true);
    expect(pantryFoods.value).toHaveLength(1);

    removeFoodFromPantry.mockResolvedValue({ data: food });
    await setInPantry(food, false);
    expect(removeFoodFromPantry).toHaveBeenCalledWith("1");
    expect(pantryFoods.value).toHaveLength(0);
  });

  test("leaves the store as it is if the request fails", async () => {
    const food = makeIngredientFood({ id: "1", name: "Salt", householdsWithIngredientFood: [] });
    foodStore.value = [food];
    addFoodToPantry.mockResolvedValue({ data: null });

    const { setInPantry } = useHouseholdPantry();
    expect(await setInPantry(food, true)).toBeNull();
    expect(foodStore.value[0]?.householdsWithIngredientFood).toEqual([]);
  });
});
