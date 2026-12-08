<template>
  <div class="mise-composer-shell">
    <!-- Top Input Row: IDE-style @-Mention Composer + View Switcher -->
    <div class="mise-composer-row">
      <div class="mise-composer-input-wrap">
        <v-icon
          size="16"
          color="primary"
          class="flex-shrink-0"
        >
          {{ $miseIcons.sparkles }}
        </v-icon>

        <!-- Pinned @-mention tokens -->
        <span
          v-for="tag in pinnedMentions"
          :key="tag"
          class="mise-pinned-token"
        >
          @{{ tag }}
          <button
            type="button"
            class="mise-token-x"
            @click="removeMention(tag)"
          >×</button>
        </span>

        <input
          v-model="composerText"
          type="text"
          class="mise-composer-input"
          placeholder="Search recipes, ingredients, -exclude, or @tag..."
          @keydown.enter.prevent="onEnter"
          @keydown.backspace="onBackspace"
        >

        <button
          v-if="composerText || pinnedMentions.length"
          type="button"
          class="mise-clear-btn"
          aria-label="Clear search"
          @click="clearAll"
        >
          ×
        </button>

        <RecipeSearchTips />

        <!-- @ Autocomplete Dropdown -->
        <div
          v-if="showAtMenu && filteredSuggestions.length"
          class="mise-at-dropdown"
        >
          <button
            v-for="sug in filteredSuggestions"
            :key="sug.id"
            type="button"
            class="mise-at-option"
            @click="pinMention(sug.id)"
          >
            <span class="mise-mono">@{{ sug.id }}</span>
            <span class="mise-at-option__desc">{{ sug.desc }}</span>
          </button>
        </div>
      </div>

      <div class="d-flex align-center flex-wrap ga-2">
        <slot name="search-action" />
        <button
          type="button"
          class="mise-filter-toggle"
          :class="{ 'mise-filter-toggle--active': showFilters }"
          @click="$emit('update:showFilters', !showFilters)"
        >
          <v-icon size="14">
            {{ $globals.icons.filter }}
          </v-icon>
          <span class="d-none d-sm-inline">Filters & Sort</span>
        </button>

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
    </div>

    <!-- Bottom Quick-Tag Strip -->
    <div class="mise-quick-strip">
      <span class="mise-quick-label">QUICK TAG:</span>
      <button
        v-for="pill in quickPills"
        :key="pill.id"
        type="button"
        class="mise-at-pill"
        :class="{ 'mise-at-pill--active': activeFilter === pill.id || pinnedMentions.includes(pill.id) }"
        @click="toggleQuickPill(pill.id)"
      >
        + @{{ pill.label }}
        <span
          v-if="pill.count !== undefined"
          class="mise-at-count"
        >{{ pill.count }}</span>
      </button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { MISE_ICONS } from "~/plugins/mise-icons";
import RecipeSearchTips from "~/components/Domain/Recipe/RecipeSearchTips.vue";

export type MiseRecipeViewMode = "cards" | "table" | "swipe";
export type MiseQuickFilter = "want-to-try" | "under30" | "top-rated" | null;

interface Props {
  viewMode: MiseRecipeViewMode;
  activeFilter: MiseQuickFilter;
  wantToTryCount?: number;
  searchQuery?: string;
  showFilters?: boolean;
}

const props = withDefaults(defineProps<Props>(), {
  wantToTryCount: 0,
  searchQuery: "",
  showFilters: false,
});

const emit = defineEmits<{
  "update:viewMode": [mode: MiseRecipeViewMode];
  "update:activeFilter": [filter: MiseQuickFilter];
  "update:searchQuery": [q: string];
  "update:showFilters": [val: boolean];
  "submit": [];
}>();

const composerText = ref(props.searchQuery);
const pinnedMentions = ref<string[]>([]);

const allSuggestions = [
  { id: "want-to-try", desc: "Persistent Want to Try Soon queue" },
  { id: "under30", desc: "Ready in 30 minutes or less" },
  { id: "top-rated", desc: "4+ star favorites" },
  { id: "dinner", desc: "Dinner recipes" },
  { id: "healthy", desc: "Healthy / lighter dishes" },
  { id: "chicken", desc: "Chicken recipes" },
  { id: "pasta", desc: "Pasta dishes" },
];

const atQuery = computed(() => {
  const m = /@([a-z0-9-]*)$/i.exec(composerText.value);
  return m ? m[1]!.toLowerCase() : null;
});

const showAtMenu = computed(() => atQuery.value !== null);

const filteredSuggestions = computed(() => {
  if (atQuery.value === null) return [];
  return allSuggestions.filter(
    s => s.id.includes(atQuery.value!) && !pinnedMentions.value.includes(s.id),
  );
});

function hasIncompleteSyntax(raw: string): boolean {
  const trimmed = raw.trim();
  if (!trimmed) return false;
  // Don't fire an invalid query while the user is mid-typing a lone "-" / "+" or unmatched quote
  if (/(?:^|\s)[+-]$/.test(trimmed)) return true;
  const quoteCount = (trimmed.match(/"/g) || []).length;
  return quoteCount % 2 === 1;
}

function buildComposedQuery(raw: string): string {
  const extraTerms = pinnedMentions.value.filter(m => !["want-to-try", "under30", "top-rated"].includes(m));
  return [raw.trim(), ...extraTerms].filter(Boolean).join(" ");
}

watch(
  () => props.searchQuery,
  (val) => {
    const incoming = val || "";
    if (incoming !== buildComposedQuery(composerText.value)) {
      composerText.value = incoming;
    }
  },
);

watch(composerText, (val) => {
  if (val.includes("@")) return;
  if (hasIncompleteSyntax(val)) return;
  emit("update:searchQuery", buildComposedQuery(val));
});

function clearAll() {
  composerText.value = "";
  pinnedMentions.value = [];
  emit("update:activeFilter", null);
  emit("update:searchQuery", "");
}

function pinMention(id: string) {
  if (!pinnedMentions.value.includes(id)) {
    pinnedMentions.value = [...pinnedMentions.value, id];
  }
  composerText.value = composerText.value.replace(/@[a-z0-9-]*$/i, "").trim();
  syncFilters();
}

function removeMention(id: string) {
  pinnedMentions.value = pinnedMentions.value.filter(m => m !== id);
  syncFilters();
}

function toggleQuickPill(id: "want-to-try" | "under30" | "top-rated") {
  if (props.activeFilter === id) {
    emit("update:activeFilter", null);
    pinnedMentions.value = pinnedMentions.value.filter(m => m !== id);
  }
  else {
    emit("update:activeFilter", id);
    if (!pinnedMentions.value.includes(id)) {
      pinnedMentions.value = [...pinnedMentions.value, id];
    }
  }
}

function syncFilters() {
  if (pinnedMentions.value.includes("want-to-try")) emit("update:activeFilter", "want-to-try");
  else if (pinnedMentions.value.includes("under30")) emit("update:activeFilter", "under30");
  else if (pinnedMentions.value.includes("top-rated")) emit("update:activeFilter", "top-rated");
  else emit("update:activeFilter", null);

  const extraTerms = pinnedMentions.value.filter(m => !["want-to-try", "under30", "top-rated"].includes(m));
  emit("update:searchQuery", [composerText.value.trim(), ...extraTerms].filter(Boolean).join(" "));
}

function onEnter() {
  if (showAtMenu.value && filteredSuggestions.value[0]) {
    pinMention(filteredSuggestions.value[0].id);
  }
  else {
    syncFilters();
    emit("submit");
  }
}

function onBackspace() {
  if (!composerText.value && pinnedMentions.value.length > 0) {
    pinnedMentions.value = pinnedMentions.value.slice(0, -1);
    syncFilters();
  }
}

const quickPills = computed(() => [
  { id: "want-to-try" as const, label: "want-to-try", count: props.wantToTryCount },
  { id: "under30" as const, label: "under30" },
  { id: "top-rated" as const, label: "top-rated" },
]);

const viewModes = [
  { id: "cards" as const, label: "Cards", icon: MISE_ICONS.viewGridOutline },
  { id: "table" as const, label: "Table", icon: MISE_ICONS.table },
  { id: "swipe" as const, label: "Swipe", icon: MISE_ICONS.cardsOutline },
];
</script>

<style scoped>
.mise-composer-shell {
  border: 1px solid var(--mise-border);
  border-radius: 10px;
  background: var(--mise-surface);
  margin-bottom: 18px;
}

.mise-composer-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--mise-border);
  flex-wrap: wrap;
}

.mise-composer-input-wrap {
  position: relative;
  flex: 1;
  min-width: 220px;
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.mise-pinned-token {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 6px;
  font-family: var(--mise-mono);
  font-size: 12px;
  font-weight: 600;
  background: var(--mise-primary-soft);
  color: var(--mise-primary);
}

.mise-token-x {
  border: none;
  background: transparent;
  color: inherit;
  cursor: pointer;
  font-size: 13px;
  line-height: 1;
}

.mise-composer-input {
  flex: 1;
  min-width: 140px;
  border: none;
  outline: none;
  background: transparent;
  font-size: 13.5px;
  color: var(--mise-text);
}

.mise-clear-btn {
  border: none;
  background: transparent;
  color: var(--mise-text-faint);
  font-size: 17px;
  line-height: 1;
  padding: 2px 6px;
  border-radius: 6px;
  cursor: pointer;
}

.mise-clear-btn:hover {
  color: var(--mise-text);
  background: var(--mise-surface-2);
}

.mise-at-dropdown {
  position: absolute;
  top: 100%;
  left: 0;
  margin-top: 6px;
  min-width: 260px;
  background: var(--mise-surface);
  border: 1px solid var(--mise-border-strong);
  border-radius: 8px;
  box-shadow: var(--mise-shadow-md);
  z-index: 50;
  padding: 4px;
}

.mise-at-option {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  padding: 7px 10px;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--mise-text);
  font-size: 12.5px;
  cursor: pointer;
  text-align: left;
}

.mise-at-option:hover {
  background: var(--mise-primary-soft);
  color: var(--mise-primary);
}

.mise-at-option__desc {
  font-size: 11px;
  color: var(--mise-text-faint);
}

.mise-quick-strip {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  padding: 8px 14px;
  background: var(--mise-surface-2);
  border-radius: 0 0 10px 10px;
}

.mise-quick-label {
  font-family: var(--mise-mono);
  font-size: 10.5px;
  font-weight: 600;
  color: var(--mise-text-faint);
  margin-right: 4px;
}

.mise-at-pill {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 9px;
  border-radius: 999px;
  font-family: var(--mise-mono);
  font-size: 11.5px;
  border: 1px dashed var(--mise-border-strong);
  background: var(--mise-surface);
  color: var(--mise-text-muted);
  cursor: pointer;
}

.mise-at-pill--active {
  border-style: solid;
  border-color: var(--mise-accent);
  background: var(--mise-primary-soft);
  color: var(--mise-accent);
  font-weight: 600;
}

.mise-at-count {
  padding: 0 5px;
  border-radius: 999px;
  font-size: 10px;
  background: var(--mise-surface-2);
}

.mise-filter-toggle {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 5px 10px;
  border-radius: 7px;
  font-size: 12px;
  font-weight: 500;
  border: 1px solid var(--mise-border-strong);
  background: var(--mise-surface);
  color: var(--mise-text-muted);
  cursor: pointer;
}

.mise-filter-toggle--active {
  border-color: var(--mise-accent);
  background: var(--mise-primary-soft);
  color: var(--mise-accent);
  font-weight: 600;
}

.mise-view-switcher {
  display: inline-flex;
  padding: 2px;
  border-radius: 8px;
  background: var(--mise-surface-2);
  border: 1px solid var(--mise-border);
}

.mise-view-btn {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 10px;
  border-radius: 6px;
  font-size: 12px;
  font-weight: 500;
  color: var(--mise-text-muted);
  cursor: pointer;
  border: none;
  background: transparent;
}

.mise-view-btn--active {
  background: var(--mise-surface);
  color: var(--mise-text);
  box-shadow: var(--mise-shadow-sm);
}
</style>
