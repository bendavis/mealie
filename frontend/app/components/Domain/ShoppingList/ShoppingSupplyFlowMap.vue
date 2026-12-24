<template>
  <div class="mise-flow-wrap">
    <div class="mise-flow-toolbar">
      <div class="d-flex align-center ga-2 flex-wrap">
        <span class="mise-flow-title">Supply Flow Map</span>
        <span class="mise-flow-hint">Click a recipe or store to trace shared ingredients · Re-route stores live</span>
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
      ref="stageRef"
      class="mise-flow-stage"
    >
      <!-- Live SVG Bezier Connectors -->
      <svg
        class="mise-flow-svg d-none d-md-block"
        :viewBox="`0 0 ${svgBox.w} ${svgBox.h}`"
        preserveAspectRatio="none"
        aria-hidden="true"
      >
        <path
          v-for="(edge, idx) in svgEdges"
          :key="idx"
          :d="edge.d"
          fill="none"
          :stroke="edge.shared ? 'var(--mise-accent)' : 'var(--mise-border-strong)'"
          :stroke-width="edge.shared ? 2 : 1.25"
          :stroke-opacity="edge.shared ? 0.72 : 0.55"
        />
      </svg>

      <div class="mise-flow-grid">
        <!-- Column 1: Recipes -->
        <div class="mise-flow-col">
          <div class="mise-flow-col__head">
            RECIPES ({{ recipeNodes.length }})
          </div>
          <button
            v-for="r in recipeNodes"
            :key="r.name"
            :ref="el => setNodeRef(`rec:${r.name}`, el as HTMLElement | null)"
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
            :ref="el => setNodeRef(`ing:${ing.key}`, el as HTMLElement | null)"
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
            <div
              v-if="stores.length > 1"
              class="mise-reroute-row mt-1"
            >
              <button
                v-for="st in stores"
                :key="st.id"
                type="button"
                class="mise-reroute-pill"
                :class="{ 'mise-reroute-pill--active': ing.storeId === st.id }"
                @click="$emit('reroute-store', ing.itemIds, st.id)"
              >
                {{ st.name }}
              </button>
            </div>
          </div>
        </div>

        <!-- Column 3: Target Stores -->
        <div class="mise-flow-col">
          <div class="mise-flow-col__head">
            STORES ({{ storeNodes.length }})
          </div>
          <button
            v-for="s in storeNodes"
            :key="s.id"
            :ref="el => setNodeRef(`store:${s.id}`, el as HTMLElement | null)"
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
  stores?: Array<{ id: string; name: string }>;
}

const props = withDefaults(defineProps<Props>(), {
  stores: () => [],
});

defineEmits<{
  "reroute-store": [itemIds: string[], targetStoreId: string];
}>();

const sharedOnly = ref(false);
const selectedRecipe = ref<string | null>(null);
const selectedStore = ref<string | null>(null);

const stageRef = ref<HTMLElement | null>(null);
const nodeEls = new Map<string, HTMLElement>();
const svgBox = reactive({ w: 800, h: 400 });
const svgEdges = ref<Array<{ d: string; shared: boolean }>>([]);

function setNodeRef(key: string, el: HTMLElement | null) {
  if (el) nodeEls.set(key, el);
  else nodeEls.delete(key);
}

const consolidated = computed(() => {
  const map = new Map<
    string,
    { key: string; name: string; quantityLabel: string; storeId: string; storeName: string; recipes: string[]; itemIds: string[] }
  >();
  for (const item of props.items) {
    const key = item.name.trim().toLowerCase();
    const existing = map.get(key);
    if (existing) {
      const recSet = new Set([...existing.recipes, ...item.recipes]);
      existing.recipes = Array.from(recSet);
      existing.itemIds.push(item.id);
    }
    else {
      map.set(key, {
        key,
        name: item.name,
        quantityLabel: item.quantityLabel,
        storeId: item.storeId,
        storeName: item.storeName,
        recipes: [...item.recipes],
        itemIds: [item.id],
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

function recomputeSvg() {
  const stage = stageRef.value;
  if (!stage) return;
  const sRect = stage.getBoundingClientRect();
  svgBox.w = Math.max(1, sRect.width);
  svgBox.h = Math.max(1, sRect.height);

  const edges: Array<{ d: string; shared: boolean }> = [];
  for (const ing of visibleIngredients.value) {
    const ingEl = nodeEls.get(`ing:${ing.key}`);
    if (!ingEl) continue;
    const iRect = ingEl.getBoundingClientRect();
    const ixLeft = iRect.left - sRect.left;
    const ixRight = iRect.right - sRect.left;
    const iy = iRect.top + iRect.height / 2 - sRect.top;
    const isShared = ing.recipes.length > 1;

    // Recipe -> Ingredient
    const recs = ing.recipes.length ? ing.recipes : ["Manual / Standalone"];
    for (const rName of recs) {
      const rEl = nodeEls.get(`rec:${rName}`);
      if (!rEl) continue;
      const rRect = rEl.getBoundingClientRect();
      const rx = rRect.right - sRect.left;
      const ry = rRect.top + rRect.height / 2 - sRect.top;
      const cx = (rx + ixLeft) / 2;
      edges.push({
        d: `M ${rx} ${ry} C ${cx} ${ry}, ${cx} ${iy}, ${ixLeft} ${iy}`,
        shared: isShared,
      });
    }

    // Ingredient -> Store
    const stEl = nodeEls.get(`store:${ing.storeId}`);
    if (stEl) {
      const stRect = stEl.getBoundingClientRect();
      const sx = stRect.left - sRect.left;
      const sy = stRect.top + stRect.height / 2 - sRect.top;
      const cx = (ixRight + sx) / 2;
      edges.push({
        d: `M ${ixRight} ${iy} C ${cx} ${iy}, ${cx} ${sy}, ${sx} ${sy}`,
        shared: isShared,
      });
    }
  }
  svgEdges.value = edges;
}

watch([visibleIngredients, () => props.items], () => {
  nextTick(() => setTimeout(recomputeSvg, 40));
}, { deep: true });

onMounted(() => {
  nextTick(() => setTimeout(recomputeSvg, 60));
  window.addEventListener("resize", recomputeSvg);
});

onUnmounted(() => {
  window.removeEventListener("resize", recomputeSvg);
});
</script>

<style scoped>
.mise-flow-wrap {
  border: 1px solid var(--mise-border);
  border-radius: 12px;
  background: var(--mise-surface);
  overflow: hidden;
}

.mise-flow-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding: 12px 16px;
  border-bottom: 1px solid var(--mise-border);
  background: var(--mise-surface-2);
}

.mise-flow-title {
  font-weight: 700;
  font-size: 14px;
}

.mise-flow-hint {
  font-size: 12px;
  color: var(--mise-text-muted);
}

.mise-flow-toggle {
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  border: 1px solid var(--mise-border-strong);
  background: var(--mise-surface);
  cursor: pointer;
}

.mise-flow-toggle--active {
  border-color: var(--mise-accent);
  background: var(--mise-primary-soft);
  color: var(--mise-accent);
}

.mise-flow-stage {
  position: relative;
}

.mise-flow-svg {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  pointer-events: none;
  z-index: 0;
}

.mise-flow-grid {
  position: relative;
  z-index: 1;
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 44px;
  padding: 16px;
}

@media (max-width: 780px) {
  .mise-flow-grid {
    grid-template-columns: 1fr;
    gap: 14px;
  }
}

.mise-flow-col {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.mise-flow-col__head {
  font-family: var(--mise-mono);
  font-size: 11px;
  font-weight: 700;
  color: var(--mise-text-muted);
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
  border: 1px solid var(--mise-border);
  background: var(--mise-surface);
  cursor: pointer;
}

.mise-flow-node--ing {
  flex-direction: column;
  align-items: stretch;
  cursor: default;
}

.mise-flow-node--active {
  border-color: var(--mise-accent);
  background: var(--mise-primary-soft);
}

.mise-flow-node--shared {
  border-left: 3px solid var(--mise-accent);
}

.mise-flow-node__name {
  font-size: 13px;
  font-weight: 600;
}

.mise-flow-node__sub {
  font-family: var(--mise-mono);
  font-size: 11px;
  color: var(--mise-text-muted);
  margin-top: 2px;
}

.mise-flow-node__badge {
  font-family: var(--mise-mono);
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 999px;
  background: var(--mise-surface-2);
}

.mise-shared-badge {
  font-family: var(--mise-mono);
  font-size: 10px;
  font-weight: 700;
  padding: 1px 6px;
  border-radius: 999px;
  background: var(--mise-primary-soft);
  color: var(--mise-accent);
  white-space: nowrap;
}

.mise-reroute-row {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

@media (max-width: 600px) {
  .mise-reroute-row {
    flex-wrap: nowrap;
    overflow-x: auto;
    scrollbar-width: none;
    gap: 6px;
  }

  .mise-reroute-row::-webkit-scrollbar {
    display: none;
  }

  .mise-reroute-row .mise-reroute-pill {
    padding: 6px 12px;
    font-size: 12px;
  }
}

.mise-reroute-pill {
  white-space: nowrap;
  flex-shrink: 0;
  padding: 2px 7px;
  border-radius: 999px;
  font-size: 10.5px;
  font-weight: 600;
  border: 1px solid var(--mise-border-strong);
  background: var(--mise-surface);
  color: var(--mise-text-muted);
  cursor: pointer;
}

.mise-reroute-pill--active {
  border-color: var(--mise-accent);
  background: var(--mise-primary-soft);
  color: var(--mise-accent);
}

.mise-flow-empty {
  padding: 36px 20px;
  text-align: center;
  font-size: 14px;
  color: var(--mise-text-muted);
}
</style>
