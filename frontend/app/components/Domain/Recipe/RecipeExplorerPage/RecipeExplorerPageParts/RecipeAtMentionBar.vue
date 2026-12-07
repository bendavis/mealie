<template>
  <div class="mise-at-bar">
    <div class="mise-at-bar__left">
      <button
        v-for="pill in quickPills"
        :key="pill.id"
        type="button"
        class="mise-at-pill"
        :class="{ 'mise-at-pill--active': activeFilter === pill.id }"
        @click="$emit('update:activeFilter', activeFilter === pill.id ? null : pill.id)"
      >
        <span class="mise-at-symbol">@</span>{{ pill.label }}
        <span
          v-if="pill.count !== undefined"
          class="mise-at-count"
        >{{ pill.count }}</span>
      </button>
    </div>

    <div class="mise-view-switcher">
      <button
        v-for="mode in viewModes"
        :key="mode.id"
        type="button"
        class="mise-view-btn"
        :class="{ 'mise-view-btn--active': viewMode === mode.id }"
        @click="$emit('update:viewMode', mode.id)"
      >
        <v-icon size="15">
          {{ mode.icon }}
        </v-icon>
        <span class="d-none d-sm-inline">{{ mode.label }}</span>
      </button>
    </div>
  </div>
</template>

<script setup lang="ts">
export type MiseRecipeViewMode = "cards" | "table" | "swipe";
export type MiseQuickFilter = "want-to-try" | "under30" | "top-rated" | null;

interface Props {
  viewMode: MiseRecipeViewMode;
  activeFilter: MiseQuickFilter;
  wantToTryCount?: number;
}

const props = withDefaults(defineProps<Props>(), {
  wantToTryCount: 0,
});

defineEmits<{
  "update:viewMode": [mode: MiseRecipeViewMode];
  "update:activeFilter": [filter: MiseQuickFilter];
}>();

const quickPills = computed(() => [
  { id: "want-to-try" as const, label: "want-to-try", count: props.wantToTryCount },
  { id: "under30" as const, label: "under30" },
  { id: "top-rated" as const, label: "top-rated" },
]);

const viewModes = [
  { id: "cards" as const, label: "Cards", icon: "mdi-view-grid-outline" },
  { id: "table" as const, label: "Table", icon: "mdi-table" },
  { id: "swipe" as const, label: "Swipe", icon: "mdi-cards-outline" },
];
</script>

<style scoped>
.mise-at-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 10px 14px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  border-radius: 10px;
  background: var(--mise-surface, #ffffff);
  margin-bottom: 18px;
}

.mise-at-bar__left {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.mise-at-pill {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 4px 10px;
  border-radius: 999px;
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 12px;
  border: 1px dashed var(--mise-border, rgba(15, 23, 42, 0.2));
  background: transparent;
  color: var(--mise-text-muted, #475569);
  cursor: pointer;
  transition: all 120ms ease;
}

.mise-at-pill:hover {
  border-style: solid;
  color: var(--mise-text, #0f172a);
}

.mise-at-pill--active {
  border-style: solid;
  border-color: var(--mise-accent, #e85d04);
  background: rgba(232, 93, 4, 0.1);
  color: var(--mise-accent, #e85d04);
  font-weight: 600;
}

.mise-at-symbol {
  opacity: 0.7;
}

.mise-at-count {
  margin-left: 3px;
  padding: 0 5px;
  border-radius: 999px;
  font-size: 10px;
  background: var(--mise-surface-2, #f1f5f9);
}

.mise-view-switcher {
  display: inline-flex;
  padding: 2px;
  border-radius: 8px;
  background: var(--mise-surface-2, #f1f5f9);
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
}

.mise-view-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 10px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--mise-text-muted, #64748b);
  cursor: pointer;
  border: none;
  background: transparent;
}

.mise-view-btn--active {
  background: var(--mise-surface, #ffffff);
  color: var(--mise-text, #0f172a);
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.06);
}
</style>
