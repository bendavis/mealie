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
          All Stores ({{ allItems.length }})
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
          :class="{ 'mise-mode-pill--active': storeMode }"
          @click="storeMode = !storeMode"
        >
          <v-icon size="14">
            mdi-cart-outline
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
        v-else-if="visibleItems.length === 0"
        class="pa-6 text-center text-medium-emphasis"
      >
        No items in this view.
      </div>

      <div
        v-for="item in visibleItems"
        :key="item.id"
        class="mise-item-row"
        :class="{ 'mise-item-row--checked': item.checked }"
      >
        <label class="mise-item-check">
          <input
            type="checkbox"
            :checked="item.checked"
            @change="toggleChecked(item)"
          >
          <div class="min-w-0">
            <div class="d-flex align-center ga-2 flex-wrap">
              <span class="mise-item-name">{{ item.display || item.note || item.food?.name || "Item" }}</span>
              <span
                v-if="isPerishable(item)"
                class="mise-exp-badge"
              >
                Perishable · Freeze?
              </span>
            </div>
            <div
              v-if="item.recipeReferences?.length"
              class="d-flex ga-1 flex-wrap mt-1"
            >
              <span
                v-for="(ref, idx) in item.recipeReferences"
                :key="idx"
                class="mise-recipe-chip"
              >
                Recipe ×{{ ref.recipeQuantity || 1 }}
              </span>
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
            :class="{ 'mise-inline-pill--active': item.shoppingListId === list.id }"
            @click="moveItemToStore(item, list.id)"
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
import type { ShoppingListSummary } from "~/lib/api/types/household";

interface RawShoppingItem {
  id: string;
  shoppingListId: string;
  checked: boolean;
  display?: string;
  note?: string;
  quantity?: number;
  food?: { id: string; name: string } | null;
  unit?: { name: string } | null;
  recipeReferences?: Array<{ recipeId: string; recipeQuantity?: number }>;
}

interface Props {
  lists: ShoppingListSummary[];
}

const props = defineProps<Props>();
const auth = useMealieAuth();

const activeStoreId = ref<string>("all");
const subView = ref<"list" | "flow">("list");
const storeMode = ref(false);
const loading = ref(false);
const allItems = ref<RawShoppingItem[]>([]);

const storeNameById = computed(() => {
  const m = new Map<string, string>();
  for (const l of props.lists) {
    m.set(l.id, l.name || "Store");
  }
  return m;
});

function countByStore(storeId: string): number {
  return allItems.value.filter(i => i.shoppingListId === storeId && !i.checked).length;
}

const visibleItems = computed(() => {
  const base = activeStoreId.value === "all"
    ? allItems.value
    : allItems.value.filter(i => i.shoppingListId === activeStoreId.value);
  return [...base].sort((a, b) => Number(a.checked) - Number(b.checked));
});

const flowItems = computed<FlowSupplyItem[]>(() =>
  allItems.value
    .filter(i => !i.checked)
    .map(i => ({
      id: i.id,
      name: i.food?.name || i.display || i.note || "Item",
      quantityLabel: [i.quantity, i.unit?.name].filter(Boolean).join(" ") || "1",
      storeId: i.shoppingListId,
      storeName: storeNameById.value.get(i.shoppingListId) || "List",
      recipes: (i.recipeReferences || []).map(r => `Recipe ${r.recipeId.slice(0, 6)}`),
    })),
);

function isPerishable(item: RawShoppingItem): boolean {
  const txt = `${item.food?.name || ""} ${item.display || ""} ${item.note || ""}`.toLowerCase();
  return ["beef", "chicken", "salmon", "shrimp", "pork", "fish", "turkey", "spinach", "berries"].some(k =>
    txt.includes(k),
  );
}

async function fetchAllItems() {
  if (!auth.isLoggedIn.value || !props.lists.length) return;
  loading.value = true;
  try {
    const res = await $fetch<{ items: RawShoppingItem[] }>("/api/households/shopping/items", {
      params: { perPage: 250 },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    allItems.value = res.items || [];
  }
  catch {
    allItems.value = [];
  }
  finally {
    loading.value = false;
  }
}

async function toggleChecked(item: RawShoppingItem) {
  const next = !item.checked;
  item.checked = next;
  try {
    await $fetch(`/api/households/shopping/items/${item.id}`, {
      method: "PUT",
      body: { ...item, checked: next },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
  }
  catch {
    item.checked = !next;
  }
}

async function moveItemToStore(item: RawShoppingItem, targetListId: string) {
  if (item.shoppingListId === targetListId) return;
  const prev = item.shoppingListId;
  item.shoppingListId = targetListId;
  try {
    await $fetch(`/api/households/shopping/items/${item.id}`, {
      method: "PUT",
      body: { ...item, shoppingListId: targetListId },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
  }
  catch {
    item.shoppingListId = prev;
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
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.14));
  background: var(--mise-surface, #ffffff);
  color: var(--mise-text-muted, #475569);
  cursor: pointer;
}

.mise-store-tab--active {
  border-color: var(--mise-accent, #e85d04);
  background: rgba(232, 93, 4, 0.1);
  color: var(--mise-accent, #e85d04);
}

.mise-mode-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 8px;
  font-size: 12px;
  font-weight: 600;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.14));
  background: var(--mise-surface, #ffffff);
  cursor: pointer;
}

.mise-mode-pill--active {
  border-color: var(--mise-accent, #e85d04);
  background: var(--mise-accent, #e85d04);
  color: #ffffff;
}

.mise-seg-toggle {
  display: inline-flex;
  padding: 2px;
  border-radius: 8px;
  background: var(--mise-surface-2, #f1f5f9);
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
}

.mise-seg-btn {
  padding: 4px 10px;
  border-radius: 6px;
  border: none;
  background: transparent;
  font-size: 12px;
  font-weight: 600;
  color: var(--mise-text-muted, #64748b);
  cursor: pointer;
}

.mise-seg-btn--active {
  background: var(--mise-surface, #ffffff);
  color: var(--mise-text, #0f172a);
}

.mise-master-list {
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  border-radius: 12px;
  background: var(--mise-surface, #ffffff);
  overflow: hidden;
}

.mise-item-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 11px 14px;
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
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
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 10px;
  font-weight: 600;
  padding: 1px 6px;
  border-radius: 999px;
  background: rgba(232, 93, 4, 0.12);
  color: var(--mise-accent, #e85d04);
}

.mise-recipe-chip {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 6px;
  background: var(--mise-surface-2, #f1f5f9);
  color: var(--mise-text-muted, #64748b);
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
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.14));
  background: transparent;
  color: var(--mise-text-muted, #64748b);
  cursor: pointer;
}

.mise-inline-pill--active {
  border-color: var(--mise-accent, #e85d04);
  background: rgba(232, 93, 4, 0.12);
  color: var(--mise-accent, #e85d04);
}
</style>
