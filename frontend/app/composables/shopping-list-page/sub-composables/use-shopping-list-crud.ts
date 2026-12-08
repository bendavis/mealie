import type { ShoppingListOut, ShoppingListItemOut, ShoppingListMultiPurposeLabelOut } from "~/lib/api/types/household";
import type { IngredientFoodOut } from "~/lib/api/types/recipe";
import { useUserApi } from "~/composables/api";
import { uuid4 } from "~/composables/use-utils";

/**
 * Composable for managing shopping list item CRUD operations
 */
export function useShoppingListCrud(
  shoppingList: Ref<ShoppingListOut | null>,
  loadingCounter: Ref<number>,
  listItems: { unchecked: ShoppingListItemOut[]; checked: ShoppingListItemOut[] },
  shoppingListItemActions: any,
  refresh: () => void,
  sortCheckedItems: (a: ShoppingListItemOut, b: ShoppingListItemOut) => number,
  updateListItemOrder: () => void,
) {
  const userApi = useUserApi();

  const createListItemData = ref<ShoppingListItemOut>(listItemFactory());
  const localLabels = ref<ShoppingListMultiPurposeLabelOut[]>();

  function listItemFactory(): ShoppingListItemOut {
    return {
      id: uuid4(),
      shoppingListId: shoppingList.value?.id || "",
      groupId: shoppingList.value?.groupId || "",
      householdId: shoppingList.value?.householdId || "",
      checked: false,
      position: shoppingList.value?.listItems?.length || 1,
      quantity: 0,
      unit: null,
      food: null,
      label: null,
      referencedRecipe: null,
      note: "",
      display: "",
      labelId: null,
      unitId: null,
      foodId: null,
      extras: {},
      recipeReferences: [],
      alternatives: [],
      createdAt: null,
      updatedAt: null,
    };
  }

  // Check/Uncheck All operations
  function checkAllItems() {
    let hasChanged = false;
    shoppingList.value?.listItems?.forEach((item) => {
      if (!item.checked) {
        hasChanged = true;
        item.checked = true;
      }
    });
    if (hasChanged) {
      updateUncheckedListItems();
    }
  }

  function uncheckAllItems() {
    let hasChanged = false;
    shoppingList.value?.listItems?.forEach((item) => {
      if (item.checked) {
        hasChanged = true;
        item.checked = false;
      }
    });
    if (hasChanged) {
      listItems.unchecked = [...listItems.unchecked, ...listItems.checked];
      listItems.checked = [];
      updateUncheckedListItems();
    }
  }

  function deleteCheckedItems() {
    const checked = shoppingList.value?.listItems?.filter(item => item.checked);

    if (!checked || checked?.length === 0) {
      return;
    }

    loadingCounter.value += 1;
    deleteListItems(checked);
    loadingCounter.value -= 1;
    refresh();
  }

  function saveListItem(item: ShoppingListItemOut) {
    if (!shoppingList.value) {
      return;
    }

    // set a temporary updatedAt timestamp prior to refresh so it appears at the top of the checked items
    item.updatedAt = new Date().toISOString();

    // make updates reflect immediately
    if (shoppingList.value.listItems) {
      shoppingList.value.listItems.forEach((oldListItem: ShoppingListItemOut, idx: number) => {
        if (oldListItem.id === item.id && shoppingList.value?.listItems) {
          shoppingList.value.listItems[idx] = item;
        }
      });
      // Immediately update checked/unchecked arrays for UI
      listItems.unchecked = shoppingList.value.listItems.filter(i => !i.checked);
      listItems.checked = shoppingList.value.listItems.filter(i => i.checked)
        .sort(sortCheckedItems);
    }

    shoppingListItemActions.updateItem(item);
    updateListItemOrder();
  }

  function deleteListItem(item: ShoppingListItemOut) {
    if (!shoppingList.value) {
      return;
    }

    shoppingListItemActions.deleteItem(item);

    // remove the item from the list immediately so the user sees the change
    if (shoppingList.value.listItems) {
      shoppingList.value.listItems = shoppingList.value.listItems.filter(itm => itm.id !== item.id);
    }

    refresh();
  }

  function deleteListItems(items: ShoppingListItemOut[]) {
    if (!shoppingList.value) {
      return;
    }

    items.forEach((item) => {
      shoppingListItemActions.deleteItem(item);
    });
    // remove the items from the list immediately so the user sees the change
    if (shoppingList.value?.listItems) {
      const deletedItems = new Set(items.map(item => item.id));
      shoppingList.value.listItems = shoppingList.value.listItems.filter(itm => !deletedItems.has(itm.id));
    }

    refresh();
  }

  function createListItem() {
    if (!createListItemData.value.foodId && !createListItemData.value.note) {
      // don't create an empty item
      return;
    }

    if (addItemToList(createListItemData.value)) {
      createListItemData.value = listItemFactory();
    }
  }

  function createListItemFromFood(food: IngredientFoodOut) {
    const item = listItemFactory();
    item.food = food;
    item.foodId = food.id;
    item.label = food.label ?? null;
    item.labelId = food.labelId ?? null;
    addItemToList(item);
  }

  function addItemToList(item: ShoppingListItemOut): boolean {
    if (!shoppingList.value) {
      return false;
    }

    loadingCounter.value += 1;

    // ensure list id is set to the current list, which may not have loaded yet in the factory
    item.shoppingListId = shoppingList.value.id;

    // ensure item is inserted into the end of the list, which may have been updated
    item.position = shoppingList.value?.listItems?.length
      ? (shoppingList.value.listItems
          .map(({ position }) => position || 0)
          .reduce((a, b) => Math.max(a, b))) + 1
      : 0;

    item.createdAt = new Date().toISOString();
    item.updatedAt = item.createdAt;

    updateListItemOrder();

    shoppingListItemActions.createItem(item);
    loadingCounter.value -= 1;

    if (shoppingList.value.listItems) {
      // add the item to the list immediately so the user sees the change
      shoppingList.value.listItems.push(item);
      updateListItemOrder();
    }
    refresh();
    return true;
  }

  function updateUncheckedListItems() {
    if (!shoppingList.value?.listItems) {
      return;
    }

    // Set position for unchecked items
    listItems.unchecked.forEach((item: ShoppingListItemOut, idx: number) => {
      item.position = idx;
      shoppingListItemActions.updateItem(item);
    });

    refresh();
  }

  // Label management
  function updateLabelOrder(labelSettings: ShoppingListMultiPurposeLabelOut[]) {
    if (!shoppingList.value) {
      return;
    }

    labelSettings.forEach((labelSetting, index) => {
      labelSetting.position = index;
      return labelSetting;
    });

    localLabels.value = labelSettings;
  }

  function cancelLabelOrder() {
    loadingCounter.value -= 1;
    if (!shoppingList.value) {
      return;
    }
    // restore original state
    localLabels.value = shoppingList.value.labelSettings;
  }

  async function saveLabelOrder(updateItemsByLabel: () => void) {
    if (!shoppingList.value || !localLabels.value || (localLabels.value === shoppingList.value.labelSettings)) {
      return;
    }

    loadingCounter.value += 1;
    const { data } = await userApi.shopping.lists.updateLabelSettings(shoppingList.value.id, localLabels.value);
    loadingCounter.value -= 1;

    if (data) {
      // update shoppingList labels using the API response
      shoppingList.value.labelSettings = (data as ShoppingListOut).labelSettings;
      updateItemsByLabel();
    }
  }

  function toggleReorderLabelsDialog(reorderLabelsDialog: Ref<boolean>) {
    // stop polling and populate localLabels
    loadingCounter.value += 1;
    reorderLabelsDialog.value = !reorderLabelsDialog.value;
    localLabels.value = shoppingList.value?.labelSettings;
  }

  return {
    createListItemData,
    localLabels,
    listItemFactory,
    checkAllItems,
    uncheckAllItems,
    deleteCheckedItems,
    saveListItem,
    deleteListItem,
    deleteListItems,
    createListItem,
    createListItemFromFood,
    updateUncheckedListItems,
    updateLabelOrder,
    cancelLabelOrder,
    saveLabelOrder,
    toggleReorderLabelsDialog,
  };
}
