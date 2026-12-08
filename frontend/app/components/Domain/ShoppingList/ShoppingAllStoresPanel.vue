<template>
  <div class="mise-all-stores">
    <!-- Top Controls Bar -->
    <div class="mise-stores-toolbar">
      <div class="d-flex align-center ga-2 flex-wrap">
        <button
          type="button"
          class="mise-store-tab"
          :class="{ 'mise-store-tab--active': activeStoreId === 'all' }"
          @click="activeStoreId = 'all'"
        >
          All Stores ({{ activeUncheckedCount }})
        </button>
        <button
          v-for="list in lists"
          :key="list.id"
          type="button"
          class="mise-store-tab"
          :class="{ 'mise-store-tab--active': activeStoreId === list.id }"
          @click="activeStoreId = list.id"
        >
          {{ list.name }} ({{ countByStore(list.id) }})
        </button>
      </div>

      <div class="d-flex align-center ga-2 flex-wrap">
        <button
          type="button"
          class="mise-mode-pill"
          :class="{ 'mise-mode-pill--active': consolidatedMode }"
          @click="consolidatedMode = !consolidatedMode"
        >
          <v-icon size="14">
            {{ $miseIcons.sparkles }}
          </v-icon>
          Consolidated: {{ consolidatedMode ? "ON" : "OFF" }}
        </button>
        <button
          type="button"
          class="mise-mode-pill"
          :class="{ 'mise-mode-pill--active': storeMode }"
          @click="storeMode = !storeMode"
        >
          <v-icon size="14">
            {{ $miseIcons.cartOutline }}
          </v-icon>
          Store Mode
        </button>
        <div class="mise-seg-toggle">
          <button
            type="button"
            class="mise-seg-btn"
            :class="{ 'mise-seg-btn--active': subView === 'list' }"
            @click="subView = 'list'"
          >
            List
          </button>
          <button
            type="button"
            class="mise-seg-btn"
            :class="{ 'mise-seg-btn--active': subView === 'flow' }"
            @click="subView = 'flow'"
          >
            Flow Map
          </button>
        </div>
      </div>
    </div>

    <!-- Flow Map View -->
    <ShoppingSupplyFlowMap
      v-if="subView === 'flow'"
      :items="flowItems"
      :stores="lists.map(l => ({ id: l.id, name: l.name || 'List' }))"
      @reroute-store="rerouteItemsToStore"
    />

    <!-- Master Item List with 1-Tap Inline Store Pills -->
    <div
      v-else
      class="mise-master-list"
      :class="{ 'mise-master-list--store-mode': storeMode }"
    >
      <div
        v-if="loading"
        class="pa-6 text-center text-medium-emphasis"
      >
        Loading shopping items across stores...
      </div>

      <div
        v-else-if="displayedRows.length === 0"
        class="pa-6 text-center text-medium-emphasis"
      >
        {{ storeMode ? "All items checked off!" : "No items in this view." }}
      </div>

      <div
        v-for="row in displayedRows"
        :key="row.key"
        class="mise-item-row"
        :class="{ 'mise-item-row--checked': row.checked }"
      >
        <label class="mise-item-check">
          <input
            type="checkbox"
            :checked="row.checked"
            @change="toggleRowChecked(row)"
          >
          <div class="min-w-0">
            <div class="d-flex align-center ga-2 flex-wrap">
              <span class="mise-item-name">{{ row.label }}</span>
              <span
                v-if="row.expBadge"
                class="mise-exp-badge"
              >
                {{ row.expBadge }}
              </span>
              <span
                v-if="row.movedFrom"
                class="mise-moved-badge"
              >
                moved from {{ row.movedFrom }}
              </span>
            </div>
            <div
              v-if="row.recipes.length"
              class="d-flex ga-1 flex-wrap mt-1"
            >
              <NuxtLink
                v-for="rec in row.recipes"
                :key="rec.id"
                :to="rec.slug ? `/g/${groupSlug}/r/${rec.slug}` : undefined"
                class="mise-recipe-chip"
                @click.stop
              >
                {{ rec.name }} ↗
              </NuxtLink>
            </div>
          </div>
        </label>

        <!-- 1-Tap Inline Store Pills (No dropdowns!) -->
        <div
          v-if="!storeMode && lists.length > 1"
          class="mise-inline-stores"
        >
          <button
            v-for="list in lists"
            :key="list.id"
            type="button"
            class="mise-inline-pill"
            :class="{ 'mise-inline-pill--active': row.shoppingListId === list.id }"
            @click="moveRowToStore(row, list.id)"
          >
            {{ list.name }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import ShoppingSupplyFlowMap, { type FlowSupplyItem } from "./ShoppingSupplyFlowMap.vue";
import type { ShoppingListIngredientAlternative, ShoppingListSummary } from "~/lib/api/types/household";

interface RawShoppingItem {
  id: string;
  shoppingListId: string;
  checked: boolean;
  display?: string;
  note?: string;
  quantity?: number;
  alternatives?: ShoppingListIngredientAlternative[];
  food?: { id: string; name: string } | null;
  unit?: { name: string } | null;
  recipeReferences?: Array<{ recipeId: string; recipeQuantity?: number }>;
}

interface MealPlanRef {
  date: string;
  recipeId?: string | null;
  recipe?: { id: string; name: string; slug: string } | null;
}

interface DisplayRow {
  key: string;
  label: string;
  checked: boolean;
  shoppingListId: string;
  items: RawShoppingItem[];
  recipes: Array<{ id: string; name: string; slug?: string }>;
  expBadge: string | null;
  movedFrom: string | null;
}

interface Props {
  lists: ShoppingListSummary[];
}

const props = defineProps<Props>();
const auth = useMealieAuth();
const groupSlug = computed(() => auth.user.value?.groupSlug || "home");

const activeStoreId = ref<string>("all");
const subView = ref<"list" | "flow">("list");
const storeMode = ref(false);
const consolidatedMode = ref(true);
const loading = ref(false);
const allItems = ref<RawShoppingItem[]>([]);
const movedFromMap = ref<Record<string, string>>({});
const recipeInfoById = ref<Record<string, { name: string; slug: string; latestDate?: string }>>({});

const storeNameById = computed(() => {
  const m = new Map<string, string>();
  for (const l of props.lists) {
    m.set(l.id, l.name || "Store");
  }
  return m;
});

const activeUncheckedCount = computed(() => allItems.value.filter(i => !i.checked).length);

function countByStore(storeId: string): number {
  return allItems.value.filter(i => i.shoppingListId === storeId && !i.checked).length;
}

function isPerishableText(txt: string): boolean {
  const low = txt.toLowerCase();
  return ["beef", "chicken", "salmon", "shrimp", "pork", "fish", "turkey", "spinach", "berries", "milk", "steak", "cod"].some(k =>
    low.includes(k),
  );
}

function computeExpBadge(items: RawShoppingItem[]): string | null {
  const sampleText = items.map(i => `${i.food?.name || ""} ${i.display || ""} ${i.note || ""}`).join(" ");
  if (!isPerishableText(sampleText)) return null;

  let latestIso: string | null = null;
  for (const item of items) {
    for (const ref of item.recipeReferences || []) {
      const info = recipeInfoById.value[ref.recipeId];
      if (info?.latestDate && (!latestIso || info.latestDate > latestIso)) {
        latestIso = info.latestDate;
      }
    }
  }
  if (!latestIso) return "Perishable";
  const target = new Date(`${latestIso}T12:00:00`);
  const diffDays = Math.round((target.getTime() - Date.now()) / (1000 * 60 * 60 * 24));
  const formatted = new Intl.DateTimeFormat("en-US", { weekday: "short", month: "short", day: "numeric" }).format(target);
  return diffDays >= 4 ? `Exp ≥ ${formatted} · Freeze?` : `Exp ≥ ${formatted}`;
}

function resolveRecipes(items: RawShoppingItem[]) {
  const seen = new Map<string, { id: string; name: string; slug?: string }>();
  for (const item of items) {
    for (const ref of item.recipeReferences || []) {
      if (!seen.has(ref.recipeId)) {
        const info = recipeInfoById.value[ref.recipeId];
        seen.set(ref.recipeId, {
          id: ref.recipeId,
          name: info?.name || `Recipe ${ref.recipeId.slice(0, 6)}`,
          slug: info?.slug,
        });
      }
    }
  }
  return Array.from(seen.values());
}

const displayedRows = computed<DisplayRow[]>(() => {
  let base = activeStoreId.value === "all"
    ? allItems.value
    : allItems.value.filter(i => i.shoppingListId === activeStoreId.value);
  if (storeMode.value) {
    base = base.filter(i => !i.checked);
  }

  if (!consolidatedMode.value) {
    return [...base]
      .sort((a, b) => Number(a.checked) - Number(b.checked))
      .map(item => ({
        key: item.id,
        label: item.display || item.note || item.food?.name || "Item",
        checked: item.checked,
        shoppingListId: item.shoppingListId,
        items: [item],
        recipes: resolveRecipes([item]),
        expBadge: computeExpBadge([item]),
        movedFrom: movedFromMap.value[item.id] || null,
      }));
  }

  // Smart Consolidation by food/name + store
  const groups = new Map<string, RawShoppingItem[]>();
  for (const item of base) {
    const foodKey = (item.food?.name || item.display || item.note || item.id).trim().toLowerCase();
    const gKey = item.alternatives?.length
      ? item.id
      : `${item.shoppingListId}::${foodKey}::${item.checked ? "1" : "0"}`;
    const bucket = groups.get(gKey) || [];
    bucket.push(item);
    groups.set(gKey, bucket);
  }

  return Array.from(groups.entries())
    .map(([key, items]) => {
      const first = items[0]!;
      let label = first.display || first.note || first.food?.name || "Item";
      if (items.length > 1 && first.food?.name) {
        const totalQty = items.reduce((acc, it) => acc + (it.quantity || 1), 0);
        const unit = first.unit?.name ? ` ${first.unit.name}` : "";
        label = `${Number(totalQty.toFixed(2))}${unit} ${first.food.name}`;
      }
      return {
        key,
        label,
        checked: first.checked,
        shoppingListId: first.shoppingListId,
        items,
        recipes: resolveRecipes(items),
        expBadge: computeExpBadge(items),
        movedFrom: movedFromMap.value[first.id] || null,
      };
    })
    .sort((a, b) => Number(a.checked) - Number(b.checked));
});

const flowItems = computed<FlowSupplyItem[]>(() =>
  allItems.value
    .filter(i => !i.checked)
    .map(i => ({
      id: i.id,
      name: (i.alternatives?.length ? i.display : i.food?.name) || i.display || i.note || "Item",
      quantityLabel: i.alternatives?.length ? "" : [i.quantity, i.unit?.name].filter(Boolean).join(" ") || "1",
      storeId: i.shoppingListId,
      storeName: storeNameById.value.get(i.shoppingListId) || "List",
      recipes: resolveRecipes([i]).map(r => r.name),
    })),
);

async function fetchAllItems() {
  if (!auth.loggedIn.value || !props.lists.length) return;
  loading.value = true;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  const today = new Date();
  const end = new Date(today);
  end.setDate(today.getDate() + 14);
  const startIso = today.toISOString().slice(0, 10);
  const endIso = end.toISOString().slice(0, 10);

  try {
    const [itemsRes, planRes, recipesRes] = await Promise.allSettled([
      $fetch<{ items: RawShoppingItem[] }>("/api/households/shopping/items", {
        params: { perPage: 250 },
        headers,
      }),
      $fetch<{ items: MealPlanRef[] }>("/api/households/mealplans", {
        params: { start_date: startIso, end_date: endIso, perPage: 100 },
        headers,
      }),
      $fetch<{ items: Array<{ id: string; name: string; slug: string }> }>("/api/recipes", {
        params: { perPage: 600 },
        headers,
      }),
    ]);

    if (itemsRes.status === "fulfilled") {
      allItems.value = itemsRes.value.items || [];
    }
    const map: Record<string, { name: string; slug: string; latestDate?: string }> = {};
    if (recipesRes.status === "fulfilled") {
      for (const rec of recipesRes.value.items || []) {
        if (rec.id && rec.name) {
          map[rec.id] = { name: rec.name, slug: rec.slug };
        }
      }
    }
    if (planRes.status === "fulfilled") {
      for (const entry of planRes.value.items || []) {
        if (entry.recipe?.id) {
          const prev = map[entry.recipe.id];
          const latestDate = prev?.latestDate && prev.latestDate > entry.date ? prev.latestDate : entry.date;
          map[entry.recipe.id] = { name: entry.recipe.name, slug: entry.recipe.slug, latestDate };
        }
      }
    }
    recipeInfoById.value = map;
  }
  finally {
    loading.value = false;
  }
}

async function toggleRowChecked(row: DisplayRow) {
  const next = !row.checked;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  for (const item of row.items) {
    item.checked = next;
    try {
      await $fetch(`/api/households/shopping/items/${item.id}`, {
        method: "PUT",
        body: { ...item, checked: next },
        headers,
      });
    }
    catch {
      item.checked = !next;
    }
  }
}

async function moveRowToStore(row: DisplayRow, targetListId: string) {
  if (row.shoppingListId === targetListId) return;
  const prevStoreName = storeNameById.value.get(row.shoppingListId) || "Store";
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  for (const item of row.items) {
    const prev = item.shoppingListId;
    item.shoppingListId = targetListId;
    movedFromMap.value = { ...movedFromMap.value, [item.id]: prevStoreName };
    try {
      await $fetch(`/api/households/shopping/items/${item.id}`, {
        method: "PUT",
        body: { ...item, shoppingListId: targetListId },
        headers,
      });
    }
    catch {
      item.shoppingListId = prev;
    }
  }
}

async function rerouteItemsToStore(itemIds: string[], targetStoreId: string) {
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  for (const id of itemIds) {
    const item = allItems.value.find(i => i.id === id);
    if (!item || item.shoppingListId === targetStoreId) continue;
    const prevStoreName = storeNameById.value.get(item.shoppingListId) || "Store";
    const prev = item.shoppingListId;
    item.shoppingListId = targetStoreId;
    movedFromMap.value = { ...movedFromMap.value, [item.id]: prevStoreName };
    try {
      await $fetch(`/api/households/shopping/items/${item.id}`, {
        method: "PUT",
        body: { ...item, shoppingListId: targetStoreId },
        headers,
      });
    }
    catch {
      item.shoppingListId = prev;
    }
  }
}

watch(() => props.lists.length, fetchAllItems, { immediate: true });
</script>

<style scoped>
.mise-stores-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.mise-store-tab {
  padding: 5px 12px;
  border-radius: 999px;
  font-size: 12px;
  font-weight: 600;
  border: 1px solid var(--mise-border-strong);
  background: var(--mise-surface);
  color: var(--mise-text-muted);
  cursor: pointer;
}

.mise-store-tab--active {
  border-color: var(--mise-accent);
  background: var(--mise-primary-soft);
  color: var(--mise-accent);
}

.mise-mode-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 8px;
  font-size: 12px;
  font-weight: 600;
  border: 1px solid var(--mise-border-strong);
  background: var(--mise-surface);
  cursor: pointer;
}

.mise-mode-pill--active {
  border-color: var(--mise-accent);
  background: var(--mise-accent);
  color: #ffffff;
}

.mise-seg-toggle {
  display: inline-flex;
  padding: 2px;
  border-radius: 8px;
  background: var(--mise-surface-2);
  border: 1px solid var(--mise-border);
}

.mise-seg-btn {
  padding: 4px 10px;
  border-radius: 6px;
  border: none;
  background: transparent;
  font-size: 12px;
  font-weight: 600;
  color: var(--mise-text-muted);
  cursor: pointer;
}

.mise-seg-btn--active {
  background: var(--mise-surface);
  color: var(--mise-text);
}

.mise-master-list {
  border: 1px solid var(--mise-border);
  border-radius: 12px;
  background: var(--mise-surface);
  overflow: hidden;
}

.mise-item-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 11px 14px;
  border-bottom: 1px solid var(--mise-border);
}

.mise-master-list--store-mode .mise-item-row {
  padding: 16px 18px;
  font-size: 16px;
}

.mise-item-row:last-child {
  border-bottom: none;
}

.mise-item-row--checked {
  opacity: 0.45;
  text-decoration: line-through;
}

.mise-item-check {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  flex: 1;
  min-width: 180px;
  cursor: pointer;
}

.mise-item-name {
  font-weight: 600;
  font-size: 14px;
}

.mise-exp-badge {
  font-family: var(--mise-mono);
  font-size: 10.5px;
  font-weight: 600;
  padding: 1px 7px;
  border-radius: 999px;
  background: var(--mise-primary-soft);
  color: var(--mise-accent);
}

.mise-moved-badge {
  font-family: var(--mise-mono);
  font-size: 10px;
  padding: 1px 6px;
  border-radius: 999px;
  background: var(--mise-surface-2);
  color: var(--mise-text-muted);
}

.mise-recipe-chip {
  font-size: 11px;
  padding: 1px 7px;
  border-radius: 6px;
  background: var(--mise-surface-2);
  color: var(--mise-text-muted);
  text-decoration: none;
}

.mise-recipe-chip:hover {
  color: var(--mise-accent);
}

.mise-inline-stores {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}

.mise-inline-pill {
  padding: 3px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 600;
  border: 1px solid var(--mise-border-strong);
  background: transparent;
  color: var(--mise-text-muted);
  cursor: pointer;
}

.mise-inline-pill--active {
  border-color: var(--mise-accent);
  background: var(--mise-primary-soft);
  color: var(--mise-accent);
}
</style>
