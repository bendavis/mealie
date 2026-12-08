<template>
  <div
    v-if="groupSlug"
    class="mise-tab-bar d-print-none"
    role="tablist"
    aria-label="Open recipes"
  >
    <!-- Pinned Slot 0: Always-visible Recipes Index -->
    <button
      type="button"
      role="tab"
      class="mise-rtab mise-rtab--pinned"
      :class="{ 'mise-rtab--active': isRecipesIndex }"
      :aria-selected="isRecipesIndex"
      @click="router.push(`/g/${groupSlug}`)"
    >
      <v-icon size="15">
        {{ $globals.icons.silverwareForkKnife }}
      </v-icon>
      <span class="mise-rtab__title">{{ $t("general.recipes") }}</span>
    </button>

    <!-- Open Recipe Tabs -->
    <div
      v-for="tab in openTabs"
      :key="`${tab.groupSlug}/${tab.slug}`"
      role="tab"
      class="mise-rtab"
      :class="{ 'mise-rtab--active': isTabActive(tab) }"
      :aria-selected="isTabActive(tab)"
      @contextmenu.prevent="openContextMenu(tab, $event)"
    >
      <button
        type="button"
        class="mise-rtab__main"
        @click="navigateToTab(tab)"
      >
        <img
          v-if="tab.imageUrl"
          :src="tab.imageUrl"
          alt=""
          class="mise-rtab__thumb"
        >
        <v-icon
          v-else
          size="14"
          class="opacity-70"
        >
          {{ $globals.icons.silverwareForkKnife }}
        </v-icon>
        <span class="mise-rtab__title">{{ tab.name }}</span>
      </button>
      <button
        type="button"
        class="mise-rtab__close"
        aria-label="Close tab"
        title="Close tab"
        @mousedown.stop
        @click.stop.prevent="handleCloseTab(tab)"
      >
        <v-icon
          size="14"
          class="mise-rtab__close-icon"
        >
          {{ $globals.icons.close }}
        </v-icon>
      </button>
    </div>

    <!-- Tab Actions Menu (Touch & Keyboard Accessible) -->
    <div
      v-if="openTabs.length > 0"
      class="mise-tab-bar__actions"
    >
      <v-menu location="bottom end">
        <template #activator="{ props: menuProps }">
          <v-btn
            v-bind="menuProps"
            size="x-small"
            variant="text"
            class="mise-tab-menu-btn"
          >
            <v-icon size="15">
              {{ $globals.icons.dotsHorizontal }}
            </v-icon>
          </v-btn>
        </template>
        <v-list density="compact">
          <v-list-item
            v-if="activeTab"
            title="Close Tab"
            @click="handleCloseTab(activeTab)"
          />
          <v-list-item
            v-if="activeTab && openTabs.length > 1"
            title="Close Others"
            @click="closeOthers(activeTab.slug, activeTab.groupSlug)"
          />
          <v-list-item
            v-if="activeTab && activeTabIndex > 0"
            title="Close Tabs to the Left"
            @click="closeLeft(activeTab.slug, activeTab.groupSlug)"
          />
          <v-list-item
            v-if="activeTab && activeTabIndex < openTabs.length - 1"
            title="Close Tabs to the Right"
            @click="closeRight(activeTab.slug, activeTab.groupSlug)"
          />
          <v-list-item
            title="Close All Tabs"
            @click="handleCloseAll()"
          />
          <v-divider
            v-if="activeTab"
            class="my-1"
          />
          <v-list-item
            v-if="activeTab"
            title="Pop Out Window"
            @click="popOutTab(activeTab)"
          />
        </v-list>
      </v-menu>
    </div>

    <!-- Right-Click Context Menu -->
    <v-menu
      v-model="ctxMenu.open"
      :target="[ctxMenu.x, ctxMenu.y]"
      location="bottom start"
    >
      <v-list
        v-if="ctxMenu.tab"
        density="compact"
      >
        <v-list-item
          title="Close Tab"
          @click="handleCloseTab(ctxMenu.tab)"
        />
        <v-list-item
          v-if="openTabs.length > 1"
          title="Close Others"
          @click="closeOthers(ctxMenu.tab.slug, ctxMenu.tab.groupSlug)"
        />
        <v-list-item
          v-if="ctxTabIndex > 0"
          title="Close Tabs to the Left"
          @click="closeLeft(ctxMenu.tab.slug, ctxMenu.tab.groupSlug)"
        />
        <v-list-item
          v-if="ctxTabIndex < openTabs.length - 1"
          title="Close Tabs to the Right"
          @click="closeRight(ctxMenu.tab.slug, ctxMenu.tab.groupSlug)"
        />
        <v-list-item
          title="Close All Tabs"
          @click="handleCloseAll()"
        />
        <v-divider class="my-1" />
        <v-list-item
          title="Pop Out Window"
          @click="popOutTab(ctxMenu.tab)"
        />
      </v-list>
    </v-menu>
  </div>
</template>

<script setup lang="ts">
import type { OpenRecipeTab } from "~/composables/use-recipe-tabs";
import { useRecipeTabs } from "~/composables/use-recipe-tabs";

const props = defineProps<{
  groupSlug: string;
}>();

const route = useRoute();
const router = useRouter();
const { $globals } = useNuxtApp();
const {
  openTabs,
  openTab,
  closeTab,
  closeOthers,
  closeLeft,
  closeRight,
  closeAll,
} = useRecipeTabs();

const ctxMenu = reactive<{ open: boolean; x: number; y: number; tab: OpenRecipeTab | null }>({
  open: false,
  x: 0,
  y: 0,
  tab: null,
});

const recentlyClosedSlug = ref<string | null>(null);

const isRecipesIndex = computed(() => route.path === `/g/${props.groupSlug}` || route.path === `/g/${props.groupSlug}/`);

function isTabActive(tab: OpenRecipeTab) {
  return route.params.slug === tab.slug;
}

const activeTab = computed<OpenRecipeTab | null>(() => {
  return openTabs.value.find(t => isTabActive(t)) ?? openTabs.value[0] ?? null;
});

const activeTabIndex = computed(() => {
  if (!activeTab.value) return -1;
  return openTabs.value.findIndex(t => t.slug === activeTab.value!.slug && t.groupSlug === activeTab.value!.groupSlug);
});

const ctxTabIndex = computed(() => {
  if (!ctxMenu.tab) return -1;
  return openTabs.value.findIndex(t => t.slug === ctxMenu.tab!.slug && t.groupSlug === ctxMenu.tab!.groupSlug);
});

// Automatically track visited recipes into the tab strip
watch(
  () => [route.params.groupSlug, route.params.slug, route.path] as const,
  ([gSlugRaw, slugRaw, path]) => {
    const slug = slugRaw as string | undefined;
    const gSlug = (gSlugRaw as string | undefined) || props.groupSlug;
    if (recentlyClosedSlug.value && slug !== recentlyClosedSlug.value) {
      recentlyClosedSlug.value = null;
    }
    if (slug && gSlug && path.includes("/r/") && !path.includes("/r/create")) {
      if (slug === recentlyClosedSlug.value) return;
      const prettyName = slug
        .split("-")
        .map(w => w.charAt(0).toUpperCase() + w.slice(1))
        .join(" ");
      openTab({
        slug,
        groupSlug: gSlug,
        name: prettyName,
      });
    }
  },
  { immediate: true },
);

function navigateToTab(tab: OpenRecipeTab) {
  recentlyClosedSlug.value = null;
  router.push(`/g/${tab.groupSlug}/r/${tab.slug}`);
}

function handleCloseTab(tab: OpenRecipeTab) {
  recentlyClosedSlug.value = tab.slug;
  const wasActive = isTabActive(tab);
  const fallback = closeTab(tab.slug, tab.groupSlug);
  if (wasActive) {
    if (fallback) {
      router.push(`/g/${fallback.groupSlug}/r/${fallback.slug}`);
    }
    else {
      router.push(`/g/${props.groupSlug}`);
    }
  }
}

function handleCloseAll() {
  const currentSlug = route.params.slug as string | undefined;
  if (currentSlug) {
    recentlyClosedSlug.value = currentSlug;
  }
  const onRecipe = route.path.includes("/r/");
  closeAll();
  if (onRecipe) {
    router.push(`/g/${props.groupSlug}`);
  }
}

function openContextMenu(tab: OpenRecipeTab, e: MouseEvent) {
  ctxMenu.tab = tab;
  ctxMenu.x = e.clientX;
  ctxMenu.y = e.clientY;
  ctxMenu.open = true;
}

function popOutTab(tab: OpenRecipeTab) {
  const url = `${window.location.origin}/g/${tab.groupSlug}/r/${tab.slug}`;
  window.open(url, `mealie_recipe_${tab.slug}`, "width=480,height=740,resizable=yes,scrollbars=yes");
}
</script>

<style scoped lang="scss">
.mise-tab-bar {
  position: sticky;
  top: 52px;
  z-index: 1005;
  display: flex;
  align-items: center;
  gap: 4px;
  overflow-x: auto;
  scrollbar-width: none;
  padding: 6px 16px 0;
  background: var(--mise-surface-2);
  border-bottom: 1px solid var(--mise-border);

  &::-webkit-scrollbar {
    display: none;
  }
}

.mise-rtab {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 0 4px 0 0;
  border-radius: 8px 8px 0 0;
  border: 1px solid transparent;
  border-bottom: none;
  font-size: 12.5px;
  font-weight: 500;
  color: var(--mise-text-muted);
  max-width: 220px;
  white-space: nowrap;
  flex-shrink: 0;
  background: transparent;
  transition:
    background 0.12s ease,
    color 0.12s ease;

  &--pinned {
    padding: 6px 10px;
    gap: 6px;
    cursor: pointer;
  }

  &:hover {
    background: var(--mise-surface-hover);
    color: var(--mise-text);
  }

  &--active {
    background: var(--mise-surface);
    border-color: var(--mise-border);
    color: var(--mise-text);
    font-weight: 600;
    box-shadow: 0 -2px 0 var(--mise-primary) inset;
  }
}

.mise-rtab__main {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 6px 6px 10px;
  border: none;
  background: transparent;
  color: inherit;
  font: inherit;
  cursor: pointer;
  min-width: 0;
  overflow: hidden;
}

.mise-rtab__thumb {
  width: 16px;
  height: 16px;
  border-radius: 3px;
  object-fit: cover;
  flex-shrink: 0;
}

.mise-rtab__title {
  overflow: hidden;
  text-overflow: ellipsis;
}

.mise-rtab__close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  flex-shrink: 0;
  position: relative;
  z-index: 2;
  border-radius: 5px;
  opacity: 0.65;
  color: inherit;
  border: none;
  background: transparent;
  cursor: pointer;

  &:hover {
    opacity: 1;
    background: var(--mise-surface-2);
    color: var(--mise-primary);
  }
}

.mise-rtab__close-icon {
  pointer-events: none;
}

.mise-tab-bar__actions {
  margin-left: auto;
  padding-bottom: 5px;
  flex-shrink: 0;
}

@media (max-width: 780px) {
  .mise-tab-bar {
    padding: 6px 10px 0;
  }
  .mise-rtab {
    max-width: 155px;
    padding: 5px 8px;
  }
}
</style>
