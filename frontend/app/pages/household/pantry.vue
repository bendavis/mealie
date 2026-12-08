<template>
  <v-container class="narrow-container">
    <div class="mise-page-head mt-2">
      <div>
        <div class="mise-page-eyebrow">
          KITCHEN · INVENTORY
        </div>
        <h1 class="mise-page-title">
          {{ $t("household.pantry") }}
        </h1>
      </div>
    </div>

    <!-- 3-State Filter Pills -->
    <div class="mise-pantry-bar mb-4">
      <div class="d-flex ga-2 flex-wrap">
        <button
          v-for="f in filters"
          :key="f.id"
          type="button"
          class="mise-filter-pill"
          :class="{ 'mise-filter-pill--active': activeFilter === f.id }"
          @click="activeFilter = f.id"
        >
          {{ f.label }}
          <span class="mise-filter-count">{{ f.count }}</span>
        </button>
      </div>
    </div>

    <v-autocomplete
      v-model="selectedFood"
      v-model:search="search"
      :items="foodsToAdd"
      item-title="name"
      return-object
      :label="$t('household.search-foods-to-add')"
      :prepend-inner-icon="$globals.icons.search"
      :loading="saving"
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

    <v-alert
      v-else-if="!filteredPantryFoods.length"
      type="info"
      variant="tonal"
      density="compact"
    >
      <div class="d-flex align-center justify-space-between ga-3 flex-wrap">
        <span>
          {{ activeFilter === "low" ? "Nothing is marked Running Low right now." : "No pantry items match this filter." }}
        </span>
        <v-btn
          size="x-small"
          variant="outlined"
          @click="activeFilter = 'all'"
        >
          Show All ({{ pantryFoods.length }})
        </v-btn>
      </div>
    </v-alert>

    <v-card
      v-else
      variant="outlined"
    >
      <v-list
        density="compact"
        class="py-0"
      >
        <template
          v-for="(food, index) in filteredPantryFoods"
          :key="food.id"
        >
          <v-divider v-if="index > 0" />
          <v-list-item class="py-2">
            <v-list-item-title class="font-weight-medium">
              {{ food.name }}
            </v-list-item-title>
            <template #append>
              <div class="d-flex align-center ga-2 flex-wrap">
                <MultiPurposeLabel
                  v-if="food.label"
                  :label="food.label"
                  size="small"
                />

                <!-- 1-Tap 3-State Stock Pills -->
                <div class="mise-stock-group">
                  <button
                    type="button"
                    class="mise-stock-pill"
                    :class="{ 'mise-stock-pill--in': getStatus(food.id) === 'in_stock' }"
                    :disabled="saving"
                    @click="updateStatus(food, 'in_stock')"
                  >
                    In Stock
                  </button>
                  <button
                    type="button"
                    class="mise-stock-pill"
                    :class="{ 'mise-stock-pill--low': getStatus(food.id) === 'low' }"
                    :disabled="saving"
                    @click="updateStatus(food, 'low')"
                  >
                    Low
                  </button>
                  <button
                    type="button"
                    class="mise-stock-pill"
                    :disabled="saving"
                    @click="updateStatus(food, 'out')"
                  >
                    Out
                  </button>
                </div>
                <v-btn
                  v-if="getStatus(food.id) === 'low'"
                  size="x-small"
                  variant="tonal"
                  color="primary"
                  :disabled="restockedIds.has(food.id)"
                  @click="restockFood(food)"
                >
                  {{ restockedIds.has(food.id) ? "Added ✓" : "+ List" }}
                </v-btn>
              </div>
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

const auth = useMealieAuth();
const { foods, pantryFoods, isInPantry, setInPantry } = useHouseholdPantry();

const stockStatuses = ref<Record<string, "in_stock" | "low">>({});
const activeFilter = ref<"all" | "in_stock" | "low">("all");
const selectedFood = ref<IngredientFoodOut | null>(null);
const search = ref("");
const saving = ref(false);
const restockedIds = ref<Set<string>>(new Set());

async function restockFood(food: IngredientFoodOut) {
  if (!auth.loggedIn.value) return;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  try {
    const lists = await $fetch<{ items: Array<{ id: string }> }>("/api/households/shopping/lists", {
      params: { perPage: 1 },
      headers,
    });
    const listId = lists.items?.[0]?.id;
    if (!listId) return;
    await $fetch("/api/households/shopping/items", {
      method: "POST",
      body: { shoppingListId: listId, foodId: food.id, note: food.name, quantity: 1 },
      headers,
    });
    const next = new Set(restockedIds.value);
    next.add(food.id);
    restockedIds.value = next;
  }
  catch {
    // Non-blocking
  }
}

function getStatus(foodId: string): "in_stock" | "low" {
  return stockStatuses.value[foodId] || "in_stock";
}

async function loadStatuses() {
  if (!auth.loggedIn.value) return;
  try {
    const res = await $fetch<{ statuses: Record<string, "in_stock" | "low"> }>("/api/households/pantry/statuses", {
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    stockStatuses.value = res.statuses || {};
  }
  catch {
    // Fallback to default in_stock
  }
}

const filters = computed(() => {
  const all = pantryFoods.value.length;
  const low = pantryFoods.value.filter(f => getStatus(f.id) === "low").length;
  return [
    { id: "all" as const, label: "All Pantry", count: all },
    { id: "in_stock" as const, label: "In Stock", count: all - low },
    { id: "low" as const, label: "Running Low", count: low },
  ];
});

const filteredPantryFoods = computed(() => {
  if (activeFilter.value === "all") return pantryFoods.value;
  return pantryFoods.value.filter(f => getStatus(f.id) === activeFilter.value);
});

const foodsToAdd = computed(() => sortFoodsByName(foods.value.filter(food => !isInPantry(food))));

async function addFood(food: IngredientFoodOut | null) {
  if (!food) return;
  saving.value = true;
  await setInPantry(food, true);
  stockStatuses.value = { ...stockStatuses.value, [food.id]: "in_stock" };
  saving.value = false;
  selectedFood.value = null;
  search.value = "";
}

async function updateStatus(food: IngredientFoodOut, status: "in_stock" | "low" | "out") {
  saving.value = true;
  try {
    await $fetch(`/api/households/pantry/${food.id}/status`, {
      method: "PUT",
      body: { status },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    if (status === "out") {
      await setInPantry(food, false);
      stockStatuses.value = Object.fromEntries(
        Object.entries(stockStatuses.value).filter(([k]) => k !== food.id),
      );
    }
    else {
      stockStatuses.value = { ...stockStatuses.value, [food.id]: status };
    }
  }
  finally {
    saving.value = false;
  }
}

onMounted(() => {
  loadStatuses();
});
</script>

<style scoped>
.mise-filter-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.14));
  background: var(--mise-surface, #ffffff);
  color: var(--mise-text-muted, #475569);
  cursor: pointer;
}

.mise-filter-pill--active {
  border-color: var(--mise-accent, #e85d04);
  background: rgba(232, 93, 4, 0.1);
  color: var(--mise-accent, #e85d04);
}

.mise-filter-count {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  opacity: 0.75;
}

.mise-stock-group {
  display: inline-flex;
  padding: 2px;
  border-radius: 8px;
  background: var(--mise-surface-2, #f1f5f9);
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
}

.mise-stock-pill {
  padding: 3px 9px;
  border-radius: 6px;
  border: none;
  background: transparent;
  font-size: 11px;
  font-weight: 600;
  color: var(--mise-text-muted, #64748b);
  cursor: pointer;
}

.mise-stock-pill--in {
  background: rgba(22, 163, 74, 0.16);
  color: #15803d;
}

.mise-stock-pill--low {
  background: rgba(245, 158, 11, 0.2);
  color: #b45309;
}
</style>
