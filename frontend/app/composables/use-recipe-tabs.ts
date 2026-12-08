import { useLocalStorage } from "@vueuse/core";

export interface OpenRecipeTab {
  slug: string;
  groupSlug: string;
  name: string;
  imageUrl?: string;
}

const STORAGE_KEY = "mealie.mise.openRecipeTabs";

// Shared singleton so AppRecipeTabBar, RecipePage, TableView, and SwipeDeck stay in sync
let _sharedTabs: ReturnType<typeof useLocalStorage<OpenRecipeTab[]>> | null = null;

function getSharedTabs() {
  if (!_sharedTabs) {
    _sharedTabs = useLocalStorage<OpenRecipeTab[]>(STORAGE_KEY, []);
  }
  return _sharedTabs;
}

export function useRecipeTabs() {
  const openTabs = getSharedTabs();

  function openTab(tab: OpenRecipeTab) {
    const existing = openTabs.value.find(
      t => t.slug === tab.slug && t.groupSlug === tab.groupSlug,
    );
    if (existing) {
      if (tab.name && tab.name !== tab.slug) {
        existing.name = tab.name;
      }
      if (tab.imageUrl) {
        existing.imageUrl = tab.imageUrl;
      }
      return;
    }
    openTabs.value = [...openTabs.value, tab];
  }

  function closeTab(slug: string, groupSlug: string): OpenRecipeTab | null {
    const idx = openTabs.value.findIndex(
      t => t.slug === slug && t.groupSlug === groupSlug,
    );
    if (idx === -1) {
      return null;
    }
    const next = openTabs.value.filter((_, i) => i !== idx);
    openTabs.value = next;
    if (!next.length) {
      return null;
    }
    return next[Math.max(0, idx - 1)] ?? null;
  }

  function closeOthers(slug: string, groupSlug: string) {
    openTabs.value = openTabs.value.filter(
      t => t.slug === slug && t.groupSlug === groupSlug,
    );
  }

  function closeLeft(slug: string, groupSlug: string) {
    const idx = openTabs.value.findIndex(
      t => t.slug === slug && t.groupSlug === groupSlug,
    );
    if (idx > 0) {
      openTabs.value = openTabs.value.slice(idx);
    }
  }

  function closeRight(slug: string, groupSlug: string) {
    const idx = openTabs.value.findIndex(
      t => t.slug === slug && t.groupSlug === groupSlug,
    );
    if (idx !== -1 && idx < openTabs.value.length - 1) {
      openTabs.value = openTabs.value.slice(0, idx + 1);
    }
  }

  function closeAll() {
    openTabs.value = [];
  }

  return {
    openTabs,
    openTab,
    closeTab,
    closeOthers,
    closeLeft,
    closeRight,
    closeAll,
  };
}
