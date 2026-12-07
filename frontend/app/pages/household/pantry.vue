<template>
  <v-container class="narrow-container">
    <BasePageTitle divider>
      <template #header>
        <v-icon size="80" color="primary">
          {{ $globals.icons.pantry }}
        </v-icon>
      </template>
      <template #title>
        {{ $t("household.pantry") }}
      </template>
      {{ $t("household.pantry-description") }}
    </BasePageTitle>

    <v-autocomplete
      v-model="selectedFood"
      v-model:search="search"
      :items="foodsToAdd"
      item-title="name"
      return-object
      :label="$t('household.search-foods-to-add')"
      :prepend-inner-icon="$globals.icons.search"
      :loading="saving"
      :disabled="saving"
      variant="outlined"
      density="comfortable"
      hide-details
      clearable
      auto-select-first
      class="mb-4"
      @update:model-value="addFood"
    />

    <v-alert
      v-if="!pantryFoods.length"
      type="info"
      variant="tonal"
      density="compact"
    >
      {{ $t("household.pantry-empty") }}
    </v-alert>

    <v-card v-else variant="outlined">
      <v-list density="compact" class="py-0">
        <template v-for="(food, index) in pantryFoods" :key="food.id">
          <v-divider v-if="index > 0" />
          <v-list-item>
            <v-list-item-title>
              {{ food.name }}
            </v-list-item-title>
            <template #append>
              <MultiPurposeLabel
                v-if="food.label"
                :label="food.label"
                size="small"
                class="mr-2"
              />
              <v-btn
                icon
                size="small"
                variant="text"
                :aria-label="$t('household.remove-from-pantry')"
                :title="$t('household.remove-from-pantry')"
                :disabled="saving"
                @click="removeFood(food)"
              >
                <v-icon>{{ $globals.icons.close }}</v-icon>
              </v-btn>
            </template>
          </v-list-item>
        </template>
      </v-list>
    </v-card>
  </v-container>
</template>

<script setup lang="ts">
import MultiPurposeLabel from "~/components/Domain/ShoppingList/MultiPurposeLabel.vue";
import { sortFoodsByName, useHouseholdPantry } from "~/composables/use-household-pantry";
import type { IngredientFoodOut } from "~/lib/api/types/recipe";

definePageMeta({
  middleware: ["auth"],
});

const i18n = useI18n();
useSeoMeta({
  title: i18n.t("household.pantry"),
});

const { foods, pantryFoods, isInPantry, setInPantry } = useHouseholdPantry();

const selectedFood = ref<IngredientFoodOut | null>(null);
const search = ref("");
const saving = ref(false);

const foodsToAdd = computed(() => sortFoodsByName(foods.value.filter(food => !isInPantry(food))));

async function addFood(food: IngredientFoodOut | null) {
  if (!food) {
    return;
  }

  saving.value = true;
  await setInPantry(food, true);
  saving.value = false;

  selectedFood.value = null;
  search.value = "";
}

async function removeFood(food: IngredientFoodOut) {
  saving.value = true;
  await setInPantry(food, false);
  saving.value = false;
}
</script>
