import { useUserApi } from "~/composables/api";
import { replaceFoodInStore, useFoodStore } from "~/composables/store";
import type { IngredientFoodOut } from "~/lib/api/types/recipe";

type PantryFood = { householdsWithIngredientFood?: string[] | null };

/** A food is in the pantry of a household when the household keeps it on hand. */
export function isFoodInPantry(food: PantryFood | null | undefined, householdSlug: string | null | undefined): boolean {
  if (!food || !householdSlug) {
    return false;
  }
  return (food.householdsWithIngredientFood ?? []).includes(householdSlug);
}

export function sortFoodsByName<T extends Pick<IngredientFoodOut, "name">>(foods: T[]): T[] {
  return [...foods].sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: "base" }));
}

/**
 * Adds foods to the pantry of the current household, or removes them.
 * The API only changes the flag of the current household. The updated food replaces the
 * food in the shared food store, so a later edit of the food does not send a stale flag.
 * This does not load the food store.
 */
export function useHouseholdPantryActions() {
  const api = useUserApi();
  const auth = useMealieAuth();

  const householdSlug = computed(() => auth.user.value?.householdSlug || "");

  function isInPantry(food: PantryFood | null | undefined) {
    return isFoodInPantry(food, householdSlug.value);
  }

  /** Returns the updated food, or null if the request failed. */
  async function setInPantry(food: Pick<IngredientFoodOut, "id">, inPantry: boolean): Promise<IngredientFoodOut | null> {
    const { data } = inPantry
      ? await api.households.addFoodToPantry(food.id)
      : await api.households.removeFoodFromPantry(food.id);

    if (!data) {
      return null;
    }

    replaceFoodInStore(data);
    return data;
  }

  return { householdSlug, isInPantry, setInPantry };
}

/** The pantry of the current household: the foods that it keeps on hand. */
export function useHouseholdPantry() {
  const actions = useHouseholdPantryActions();
  const { store: foods } = useFoodStore();

  const pantryFoods = computed(() => sortFoodsByName(foods.value.filter(food => actions.isInPantry(food))));

  return {
    ...actions,
    foods,
    pantryFoods,
  };
}
