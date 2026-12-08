import { ref } from "vue";

export interface OpenRecipeTab {
  slug: string;
  groupSlug: string;
  name: string;
  imageUrl?: string;
}

const STORAGE_KEY = "mealie.mise.openRecipeTabs";

function loadInitialTabs(): OpenRecipeTab[] {
  if (typeof window === "undefined") return [];
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  }
  catch {
    return [];
  }
}

const openTabs = ref<OpenRecipeTab[]>(loadInitialTabs());

function persist() {
  if (typeof window === "undefined") return;
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(openTabs.value));
  }
  catch {
    // Ignore storage quota errors
  }
}

export function useRecipeTabs() {
  function openTab(tab: OpenRecipeTab) {
    const idx = openTabs.value.findIndex(
      t => t.slug === tab.slug && t.groupSlug === tab.groupSlug,
    );
    if (idx !== -1) {
      const existing = openTabs.value[idx]!;
      const updated: OpenRecipeTab = {
        ...existing,
        name: tab.name && tab.name !== tab.slug ? tab.name : existing.name,
        imageUrl: tab.imageUrl || existing.imageUrl,
      };
      openTabs.value = openTabs.value.map((t, i) => (i === idx ? updated : t));
      persist();
      return;
    }
    openTabs.value = [...openTabs.value, tab];
    persist();
  }

  function updateTabMeta(slug: string, groupSlug: string, meta: { name?: string; imageUrl?: string }) {
    const idx = openTabs.value.findIndex(
      t => t.slug === slug && t.groupSlug === groupSlug,
    );
    if (idx === -1) return;
    const existing = openTabs.value[idx]!;
    openTabs.value = openTabs.value.map((t, i) =>
      i === idx
        ? { ...existing, name: meta.name || existing.name, imageUrl: meta.imageUrl || existing.imageUrl }
        : t,
    );
    persist();
  }

  function closeTab(slug: string, groupSlug: string): OpenRecipeTab | null {
    let idx = openTabs.value.findIndex(
      t => t.slug === slug && t.groupSlug === groupSlug,
    );
    if (idx === -1) {
      idx = openTabs.value.findIndex(t => t.slug === slug);
    }
    if (idx === -1) {
      return null;
    }
    const next = openTabs.value.filter((_, i) => i !== idx);
    openTabs.value = next;
    persist();
    if (!next.length) {
      return null;
    }
    return next[Math.max(0, idx - 1)] ?? null;
  }

  function closeOthers(slug: string, groupSlug: string) {
    openTabs.value = openTabs.value.filter(
      t => t.slug === slug && t.groupSlug === groupSlug,
    );
    persist();
  }

  function closeLeft(slug: string, groupSlug: string) {
    const idx = openTabs.value.findIndex(
      t => t.slug === slug && t.groupSlug === groupSlug,
    );
    if (idx > 0) {
      openTabs.value = openTabs.value.slice(idx);
      persist();
    }
  }

  function closeRight(slug: string, groupSlug: string) {
    const idx = openTabs.value.findIndex(
      t => t.slug === slug && t.groupSlug === groupSlug,
    );
    if (idx !== -1 && idx < openTabs.value.length - 1) {
      openTabs.value = openTabs.value.slice(0, idx + 1);
      persist();
    }
  }

  function closeAll() {
    openTabs.value = [];
    persist();
  }

  return {
    openTabs,
    openTab,
    updateTabMeta,
    closeTab,
    closeOthers,
    closeLeft,
    closeRight,
    closeAll,
  };
}
