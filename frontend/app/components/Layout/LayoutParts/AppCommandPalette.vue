<template>
  <v-dialog
    :model-value="modelValue"
    max-width="620"
    content-class="mise-cmd-dialog"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div class="mise-cmd">
      <div class="mise-cmd__input-row">
        <v-icon
          size="18"
          class="mise-cmd__icon"
        >
          {{ $miseIcons.magnify }}
        </v-icon>
        <input
          ref="inputRef"
          v-model="query"
          type="text"
          class="mise-cmd__input"
          placeholder="Jump to recipe, page, list, or action..."
          @keydown.down.prevent="moveSelection(1)"
          @keydown.up.prevent="moveSelection(-1)"
          @keydown.enter.prevent="executeSelected"
        >
        <kbd class="mise-kbd mise-mono">ESC</kbd>
      </div>

      <div class="mise-cmd__body">
        <!-- Live Recipe Results -->
        <div
          v-if="recipeHits.length"
          class="mise-cmd__group"
        >
          <div class="mise-cmd__group-title">
            RECIPES
          </div>
          <button
            v-for="(item, idx) in recipeHits"
            :key="`r-${item.id}`"
            type="button"
            class="mise-cmd__item"
            :class="{ 'mise-cmd__item--active': selectedIndex === idx }"
            @mouseenter="selectedIndex = idx"
            @click="runItem(allItems[idx]!)"
          >
            <v-icon size="16">
              {{ $miseIcons.forkKnife }}
            </v-icon>
            <span class="text-truncate">{{ item.title }}</span>
            <span class="mise-cmd__hint">{{ item.hint }}</span>
          </button>
        </div>

        <!-- Navigation & Quick Actions -->
        <div
          v-if="actionHits.length"
          class="mise-cmd__group"
        >
          <div class="mise-cmd__group-title">
            PAGES & ACTIONS
          </div>
          <button
            v-for="(item, offset) in actionHits"
            :key="item.id"
            type="button"
            class="mise-cmd__item"
            :class="{ 'mise-cmd__item--active': selectedIndex === recipeHits.length + offset }"
            @mouseenter="selectedIndex = recipeHits.length + offset"
            @click="runItem(item)"
          >
            <v-icon size="16">
              {{ item.icon }}
            </v-icon>
            <span class="text-truncate">{{ item.title }}</span>
            <span class="mise-cmd__hint">{{ item.hint }}</span>
          </button>
        </div>

        <div
          v-if="allItems.length === 0"
          class="mise-cmd__empty"
        >
          No matching recipes or actions. Press Enter to ask Kitchen Assistant.
        </div>
      </div>

      <div class="mise-cmd__foot">
        <span><kbd class="mise-kbd">↑↓</kbd> Navigate</span>
        <span><kbd class="mise-kbd">↵</kbd> Open</span>
        <span><kbd class="mise-kbd">⌘J</kbd> Ask AI</span>
      </div>
    </div>
  </v-dialog>
</template>

<script setup lang="ts">
import { MISE_ICONS } from "~/plugins/mise-icons";
import { useMisePreferences } from "~/composables/use-mise-preferences";
import { useToggleDarkMode } from "~/composables/use-utils";

interface CmdItem {
  id: string;
  title: string;
  hint: string;
  icon: string;
  action: () => void;
}

interface Props {
  modelValue: boolean;
  groupSlug: string;
}

const props = defineProps<Props>();

const emit = defineEmits<{
  "update:modelValue": [val: boolean];
  "open-ai": [initialPrompt?: string];
  "open-import": [];
}>();

const router = useRouter();
const auth = useMealieAuth();
const toggleDark = useToggleDarkMode();
const { setAccent, accent } = useMisePreferences();

const query = ref("");
const selectedIndex = ref(0);
const inputRef = ref<HTMLInputElement | null>(null);
const recipeResults = ref<Array<{ id: string; slug: string; name: string; totalTime?: string | null }>>([]);
let searchTimer: ReturnType<typeof setTimeout> | null = null;

function close() {
  emit("update:modelValue", false);
}

const baseActions = computed<CmdItem[]>(() => [
  {
    id: "go-home",
    title: "Home & Recipes",
    hint: "Page",
    icon: MISE_ICONS.homeOutline,
    action: () => router.push(`/g/${props.groupSlug}`),
  },
  {
    id: "go-planner",
    title: "Meal Planner",
    hint: "Page",
    icon: MISE_ICONS.calendarMonthOutline,
    action: () => router.push("/household/mealplan/planner"),
  },
  {
    id: "go-lists",
    title: "Shopping Lists & Flow Map",
    hint: "Page",
    icon: MISE_ICONS.cartOutline,
    action: () => router.push("/shopping-lists"),
  },
  {
    id: "go-pantry",
    title: "3-State Pantry",
    hint: "Page",
    icon: MISE_ICONS.fridgeOutline,
    action: () => router.push("/household/pantry"),
  },
  {
    id: "go-timeline",
    title: "Cooking Timeline & Stats",
    hint: "Page",
    icon: MISE_ICONS.timelineVariant,
    action: () => router.push(`/g/${props.groupSlug}/recipes/timeline`),
  },
  {
    id: "act-import",
    title: "Import or Create Recipe",
    hint: "Action",
    icon: MISE_ICONS.plusCircleOutline,
    action: () => emit("open-import"),
  },
  {
    id: "act-ai",
    title: "Ask Kitchen Assistant",
    hint: "⌘J",
    icon: MISE_ICONS.sparkles,
    action: () => emit("open-ai"),
  },
  {
    id: "act-theme",
    title: "Toggle Light / Dark Theme",
    hint: "Theme",
    icon: MISE_ICONS.themeLightDark,
    action: () => toggleDark(),
  },
  {
    id: "act-accent",
    title: "Cycle Accent Color (Persimmon / Cobalt / Emerald)",
    hint: accent.value,
    icon: MISE_ICONS.paletteOutline,
    action: () => {
      const order = ["persimmon", "cobalt", "emerald"] as const;
      const next = order[(order.indexOf(accent.value) + 1) % order.length]!;
      setAccent(next);
    },
  },
]);

const recipeHits = computed<CmdItem[]>(() =>
  recipeResults.value.map(r => ({
    id: r.id,
    title: r.name,
    hint: r.totalTime || "Recipe",
    icon: MISE_ICONS.forkKnife,
    action: () => router.push(`/g/${props.groupSlug}/r/${r.slug}`),
  })),
);

const actionHits = computed<CmdItem[]>(() => {
  const q = query.value.trim().toLowerCase();
  if (!q) return baseActions.value;
  return baseActions.value.filter(a => a.title.toLowerCase().includes(q) || a.hint.toLowerCase().includes(q));
});

const allItems = computed(() => [...recipeHits.value, ...actionHits.value]);

watch(query, (val) => {
  selectedIndex.value = 0;
  if (searchTimer) clearTimeout(searchTimer);
  const clean = val.trim();
  if (clean.length < 2) {
    recipeResults.value = [];
    return;
  }
  searchTimer = setTimeout(async () => {
    try {
      const res = await $fetch<{ items: Array<{ id: string; slug: string; name: string; totalTime?: string | null }> }>(
        "/api/recipes",
        {
          params: { search: clean, perPage: 6 },
          headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
        },
      );
      recipeResults.value = res.items || [];
    }
    catch {
      recipeResults.value = [];
    }
  }, 150);
});

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      query.value = "";
      recipeResults.value = [];
      selectedIndex.value = 0;
      nextTick(() => inputRef.value?.focus());
    }
  },
);

function moveSelection(delta: number) {
  if (!allItems.value.length) return;
  selectedIndex.value = (selectedIndex.value + delta + allItems.value.length) % allItems.value.length;
}

function runItem(item: CmdItem) {
  close();
  item.action();
}

function executeSelected() {
  const item = allItems.value[selectedIndex.value];
  if (item) {
    runItem(item);
  }
  else if (query.value.trim()) {
    const prompt = query.value.trim();
    close();
    emit("open-ai", prompt);
  }
}

function onGlobalKey(e: KeyboardEvent) {
  const target = e.target as HTMLElement | null;
  const inInput = target && ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName);
  if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
    e.preventDefault();
    emit("update:modelValue", !props.modelValue);
  }
  else if (!inInput && e.key === "/" && !e.metaKey && !e.ctrlKey && !e.altKey) {
    e.preventDefault();
    emit("update:modelValue", true);
  }
}

onMounted(() => window.addEventListener("keydown", onGlobalKey));
onUnmounted(() => window.removeEventListener("keydown", onGlobalKey));
</script>

<style scoped>
.mise-cmd {
  background: var(--mise-surface);
  border: 1px solid var(--mise-border-strong);
  border-radius: 12px;
  overflow: hidden;
  box-shadow: var(--mise-shadow-md);
}

.mise-cmd__input-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--mise-border);
}

.mise-cmd__icon {
  color: var(--mise-text-faint);
}

.mise-cmd__input {
  flex: 1;
  border: none;
  outline: none;
  background: transparent;
  font-size: 15px;
  color: var(--mise-text);
}

.mise-cmd__body {
  max-height: 360px;
  overflow-y: auto;
  padding: 8px;
}

.mise-cmd__group {
  margin-bottom: 8px;
}

.mise-cmd__group-title {
  font-family: var(--mise-mono);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.08em;
  color: var(--mise-text-faint);
  padding: 4px 10px;
}

.mise-cmd__item {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 7px;
  border: none;
  background: transparent;
  color: var(--mise-text);
  font-size: 13.5px;
  cursor: pointer;
  text-align: left;
}

.mise-cmd__item--active {
  background: var(--mise-primary-soft);
  color: var(--mise-primary);
  font-weight: 600;
}

.mise-cmd__hint {
  margin-left: auto;
  font-family: var(--mise-mono);
  font-size: 11px;
  color: var(--mise-text-faint);
}

.mise-cmd__empty {
  padding: 24px 14px;
  text-align: center;
  font-size: 13px;
  color: var(--mise-text-muted);
}

.mise-cmd__foot {
  display: flex;
  align-items: center;
  gap: 16px;
  padding: 8px 14px;
  border-top: 1px solid var(--mise-border);
  background: var(--mise-surface-2);
  font-size: 11px;
  color: var(--mise-text-muted);
}

.mise-kbd {
  font-family: var(--mise-mono);
  font-size: 10px;
  padding: 1px 5px;
  border-radius: 4px;
  border: 1px solid var(--mise-border-strong);
  background: var(--mise-surface);
}
</style>
