<template>
  <div class="mise-flow-wrap">
    <div class="mise-flow-toolbar">
      <div class="d-flex align-center ga-2 flex-wrap">
        <span class="mise-flow-title">Supply Flow Map</span>
        <span class="mise-flow-hint">Click a recipe or store to trace shared ingredients</span>
      </div>
      <div class="d-flex align-center ga-2">
        <button
          type="button"
          class="mise-flow-toggle"
          :class="{ 'mise-flow-toggle--active': sharedOnly }"
          @click="sharedOnly = !sharedOnly"
        >
          Shared Ingredients Only ({{ sharedCount }})
        </button>
        <button
          v-if="selectedRecipe || selectedStore"
          type="button"
          class="mise-flow-toggle"
          @click="selectedRecipe = null; selectedStore = null"
        >
          Clear Filter
        </button>
      </div>
    </div>

    <div
      v-if="visibleIngredients.length === 0"
      class="mise-flow-empty"
    >
      No ingredients match this filter. Add recipes to your shopping lists to visualize their supply flow.
    </div>

    <div
      v-else
      class="mise-flow-grid"
    >
      <!-- Column 1: Recipes -->
      <div class="mise-flow-col">
        <div class="mise-flow-col__head">
          RECIPES ({{ recipeNodes.length }})
        </div>
        <button
          v-for="r in recipeNodes"
          :key="r.name"
          type="button"
          class="mise-flow-node"
          :class="{ 'mise-flow-node--active': selectedRecipe === r.name }"
          @click="selectedRecipe = selectedRecipe === r.name ? null : r.name"
        >
          <span class="mise-flow-node__name text-truncate">{{ r.name }}</span>
          <span class="mise-flow-node__badge">{{ r.count }}</span>
        </button>
      </div>

      <!-- Column 2: Consolidated Ingredients -->
      <div class="mise-flow-col">
        <div class="mise-flow-col__head">
          INGREDIENTS ({{ visibleIngredients.length }})
        </div>
        <div
          v-for="ing in visibleIngredients"
          :key="ing.key"
          class="mise-flow-node mise-flow-node--ing"
          :class="{
            'mise-flow-node--shared': ing.recipes.length > 1,
          }"
        >
          <div class="d-flex align-center justify-space-between ga-2">
            <span class="mise-flow-node__name text-truncate">{{ ing.name }}</span>
            <span
              v-if="ing.recipes.length > 1"
              class="mise-shared-badge"
            >
              {{ ing.recipes.length }}× shared
            </span>
          </div>
          <div class="mise-flow-node__sub">
            {{ ing.quantityLabel }} → {{ ing.storeName }}
          </div>
        </div>
      </div>

      <!-- Column 3: Target Stores / Pantry -->
      <div class="mise-flow-col">
        <div class="mise-flow-col__head">
          STORES ({{ storeNodes.length }})
        </div>
        <button
          v-for="s in storeNodes"
          :key="s.id"
          type="button"
          class="mise-flow-node"
          :class="{ 'mise-flow-node--active': selectedStore === s.id }"
          @click="selectedStore = selectedStore === s.id ? null : s.id"
        >
          <span class="mise-flow-node__name text-truncate">{{ s.name }}</span>
          <span class="mise-flow-node__badge">{{ s.count }}</span>
        </button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
export interface FlowSupplyItem {
  id: string;
  name: string;
  quantityLabel: string;
  storeId: string;
  storeName: string;
  recipes: string[];
}

interface Props {
  items: FlowSupplyItem[];
}

const props = defineProps<Props>();

const sharedOnly = ref(false);
const selectedRecipe = ref<string | null>(null);
const selectedStore = ref<string | null>(null);

const consolidated = computed(() => {
  const map = new Map<string, { key: string; name: string; quantityLabel: string; storeId: string; storeName: string; recipes: string[] }>();
  for (const item of props.items) {
    const key = item.name.trim().toLowerCase();
    const existing = map.get(key);
    if (existing) {
      const recSet = new Set([...existing.recipes, ...item.recipes]);
      existing.recipes = Array.from(recSet);
    }
    else {
      map.set(key, {
        key,
        name: item.name,
        quantityLabel: item.quantityLabel,
        storeId: item.storeId,
        storeName: item.storeName,
        recipes: [...item.recipes],
      });
    }
  }
  return Array.from(map.values());
});

const sharedCount = computed(() => consolidated.value.filter(i => i.recipes.length > 1).length);

const visibleIngredients = computed(() => {
  return consolidated.value.filter((i) => {
    if (sharedOnly.value && i.recipes.length < 2) return false;
    if (selectedRecipe.value && !i.recipes.includes(selectedRecipe.value)) return false;
    if (selectedStore.value && i.storeId !== selectedStore.value) return false;
    return true;
  });
});

const recipeNodes = computed(() => {
  const counts = new Map<string, number>();
  for (const ing of consolidated.value) {
    const recs = ing.recipes.length ? ing.recipes : ["Manual / Standalone"];
    for (const r of recs) {
      counts.set(r, (counts.get(r) || 0) + 1);
    }
  }
  return Array.from(counts.entries())
    .map(([name, count]) => ({ name, count }))
    .sort((a, b) => b.count - a.count);
});

const storeNodes = computed(() => {
  const map = new Map<string, { id: string; name: string; count: number }>();
  for (const ing of consolidated.value) {
    const cur = map.get(ing.storeId);
    if (cur) cur.count += 1;
    else map.set(ing.storeId, { id: ing.storeId, name: ing.storeName, count: 1 });
  }
  return Array.from(map.values()).sort((a, b) => b.count - a.count);
});
</script>

<style scoped>
.mise-flow-wrap {
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  border-radius: 12px;
  background: var(--mise-surface, #ffffff);
  overflow: hidden;
}

.mise-flow-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
  background: var(--mise-surface-2, #f8fafc);
}

.mise-flow-title {
  font-weight: 700;
  font-size: 14px;
}

.mise-flow-hint {
  font-size: 12px;
  color: var(--mise-text-muted, #64748b);
}

.mise-flow-toggle {
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.16));
  background: var(--mise-surface, #ffffff);
  cursor: pointer;
}

.mise-flow-toggle--active {
  border-color: var(--mise-accent, #e85d04);
  background: rgba(232, 93, 4, 0.12);
  color: var(--mise-accent, #e85d04);
}

.mise-flow-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 14px;
  padding: 16px;
}

@media (max-width: 780px) {
  .mise-flow-grid {
    grid-template-columns: 1fr;
  }
}

.mise-flow-col {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.mise-flow-col__head {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  font-weight: 700;
  color: var(--mise-text-muted, #64748b);
  margin-bottom: 2px;
}

.mise-flow-node {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
  text-align: left;
  padding: 9px 12px;
  border-radius: 8px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  background: var(--mise-surface, #ffffff);
  cursor: pointer;
}

.mise-flow-node--ing {
  flex-direction: column;
  align-items: stretch;
  cursor: default;
}

.mise-flow-node--active {
  border-color: var(--mise-accent, #e85d04);
  background: rgba(232, 93, 4, 0.08);
}

.mise-flow-node--shared {
  border-left: 3px solid var(--mise-accent, #e85d04);
}

.mise-flow-node__name {
  font-size: 13px;
  font-weight: 600;
}

.mise-flow-node__sub {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  color: var(--mise-text-muted, #64748b);
  margin-top: 2px;
}

.mise-flow-node__badge {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 999px;
  background: var(--mise-surface-2, #f1f5f9);
}

.mise-shared-badge {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 10px;
  font-weight: 700;
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(232, 93, 4, 0.14);
  color: var(--mise-accent, #e85d04);
  white-space: nowrap;
}

.mise-flow-empty {
  padding: 36px 20px;
  text-align: center;
  font-size: 14px;
  color: var(--mise-text-muted, #64748b);
}
</style>
