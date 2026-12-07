import type { ShoppingListItemOut, ShoppingListOut, ShoppingListPantryItemOut } from "~/lib/api/types/household";
import { useUserApi } from "~/composables/api";

type ListWithRecipes = Pick<ShoppingListOut, "recipeReferences" | "listItems">;

/**
 * A key for the recipes on the list. It changes only when a recipe is added to or removed from the list,
 * so a poll that replaces the list object does not cause a new request.
 */
export function getListRecipeKey(shoppingList: ListWithRecipes | null | undefined): string {
  if (!shoppingList) {
    return "";
  }

  const recipeIds = new Set<string>();
  shoppingList.recipeReferences?.forEach(ref => recipeIds.add(ref.recipeId));
  shoppingList.listItems?.forEach(item => item.recipeReferences?.forEach(ref => recipeIds.add(ref.recipeId)));
  return [...recipeIds].sort().join(",");
}

/** The pantry foods that are not on the list. Checked items count as on the list. */
export function getPantryCheckItems(
  pantryItems: ShoppingListPantryItemOut[],
  listItems: Pick<ShoppingListItemOut, "foodId">[],
): ShoppingListPantryItemOut[] {
  const foodIdsOnList = new Set(listItems.map(item => item.foodId).filter(Boolean));
  return pantryItems.filter(pantryItem => !foodIdsOnList.has(pantryItem.food.id));
}

/**
 * The pantry check of a shopping list: the foods that the recipes on the list need
 * and that the household expects to have at home.
 */
export function useShoppingListPantry(shoppingList: Ref<ShoppingListOut | null>) {
  const userApi = useUserApi();
  const pantryItems = ref<ShoppingListPantryItemOut[]>([]);

  const recipeKey = computed(() => getListRecipeKey(shoppingList.value));

  async function refreshPantryItems() {
    const listId = shoppingList.value?.id;
    if (!listId || !recipeKey.value) {
      pantryItems.value = [];
      return;
    }

    // a failed request (for example offline) keeps the last result
    const { data } = await userApi.shopping.lists.getPantryItems(listId);
    if (data) {
      pantryItems.value = data;
    }
  }

  watch(recipeKey, refreshPantryItems, { immediate: true });

  const pantryCheckItems = computed(() =>
    getPantryCheckItems(pantryItems.value, shoppingList.value?.listItems ?? []),
  );

  return {
    pantryCheckItems,
    refreshPantryItems,
  };
}
