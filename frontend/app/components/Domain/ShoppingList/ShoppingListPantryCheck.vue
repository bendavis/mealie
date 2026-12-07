<template>
  <v-expansion-panels v-model="panel" flat rounded class="shopping-list-pantry-check">
    <v-expansion-panel>
      <v-expansion-panel-title class="border-solid border-thin py-1">
        <div class="d-flex align-center ga-2">
          <v-icon size="small">
            {{ $globals.icons.pantry }}
          </v-icon>
          <span>{{ $t("shopping-list.pantry-check") }}</span>
          <v-chip size="x-small" label>
            {{ items.length }}
          </v-chip>
        </div>
      </v-expansion-panel-title>
      <v-expansion-panel-text>
        <div class="text-caption text-medium-emphasis pb-1">
          {{ $t("shopping-list.pantry-check-description") }}
        </div>
        <v-list density="compact" class="py-0 bg-transparent">
          <v-list-item
            v-for="item in items"
            :key="item.food.id"
            class="px-0"
          >
            <v-list-item-title>
              {{ item.food.name }}
            </v-list-item-title>
            <v-list-item-subtitle v-if="recipeNames(item).length">
              {{ recipeNames(item).join(", ") }}
            </v-list-item-subtitle>
            <template #append>
              <v-btn
                size="small"
                variant="tonal"
                color="primary"
                :prepend-icon="$globals.icons.cartPlus"
                @click="$emit('add', item.food)"
              >
                {{ $t("general.add") }}
              </v-btn>
            </template>
          </v-list-item>
        </v-list>
      </v-expansion-panel-text>
    </v-expansion-panel>
  </v-expansion-panels>
</template>

<script setup lang="ts">
import type { ShoppingListPantryItemOut } from "~/lib/api/types/household";
import type { IngredientFoodOut, RecipeSummary } from "~/lib/api/types/recipe";

const props = defineProps<{
  items: ShoppingListPantryItemOut[];
  recipes?: Map<string, RecipeSummary>;
}>();

defineEmits<{
  add: [food: IngredientFoodOut];
}>();

const panel = ref<number | undefined>(undefined);

function recipeNames(item: ShoppingListPantryItemOut): string[] {
  return item.recipeIds
    .map(id => props.recipes?.get(id)?.name)
    .filter((name): name is string => !!name);
}
</script>
