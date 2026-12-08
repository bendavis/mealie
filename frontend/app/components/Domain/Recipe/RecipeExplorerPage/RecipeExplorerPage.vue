<template>
  <div class="mise-explorer-container">
    <RecipeAtMentionBar
      v-model:view-mode="viewMode"
      v-model:active-filter="quickFilter"
      v-model:search-query="composerSearch"
      v-model:show-filters="showAdvancedFilters"
      :want-to-try-count="wantToTryIds.size"
    >
      <template v-if="isOwnGroup && group?.aiProviderSettings?.jevConfigured" #search-action>
        <RecipeJevSearch :key="groupSlug" :group-slug="groupSlug" />
      </template>
    </RecipeAtMentionBar>

    <div
      v-show="showAdvancedFilters"
      class="mise-advanced-filters mb-4"
    >
      <RecipeExplorerPageSearch
        ref="searchComponent"
        @ready="onSearchReady"
      />
    </div>

    <div class="pb-16">
      <RecipeTableView
        v-if="ready && viewMode === 'table'"
        :recipes="displayedRecipes"
        :group-slug="groupSlug"
        :want-to-try-ids="wantToTryIds"
        :search="composerSearch"
        :quick-filter="quickFilter"
        @toggle-want-to-try="toggleWantToTry"
      />

      <RecipeSwipeDeck
        v-else-if="ready && viewMode === 'swipe'"
        :recipes="displayedRecipes"
        :group-slug="groupSlug"
        @want-to-try="addWantToTry"
      />

      <RecipeCardSection
        v-else-if="ready"
        :icon="$globals.icons.silverwareForkKnife"
        :title="$t('general.recipes')"
        :recipes="displayedRecipes"
        :query="searchQuery"
        disable-sort
        @item-selected="onItemSelected"
        @replace-recipes="replaceRecipes"
        @append-recipes="appendRecipes"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import RecipeExplorerPageSearch from "./RecipeExplorerPageParts/RecipeExplorerPageSearch.vue";
import RecipeAtMentionBar, { type MiseQuickFilter, type MiseRecipeViewMode } from "./RecipeExplorerPageParts/RecipeAtMentionBar.vue";
import RecipeTableView from "./RecipeExplorerPageParts/RecipeTableView.vue";
import RecipeSwipeDeck from "./RecipeExplorerPageParts/RecipeSwipeDeck.vue";
import RecipeJevSearch from "~/components/Domain/Recipe/RecipeJevSearch.vue";
import { useLoggedInState } from "~/composables/use-logged-in-state";
import RecipeCardSection from "~/components/Domain/Recipe/RecipeCardSection.vue";
import { useLazyRecipes } from "~/composables/recipes";
import type { RecipeSummary } from "~/lib/api/types/recipe";

const auth = useMealieAuth();
const route = useRoute();
const { isOwnGroup } = useLoggedInState();
const { group } = useGroupSelf();
const groupSlug = computed(() => (route.params.groupSlug as string) || auth.user.value?.groupSlug || "");

const { recipes, appendRecipes, replaceRecipes } = useLazyRecipes(isOwnGroup.value ? null : groupSlug.value);

const ready = ref(false);
const searchComponent = ref<InstanceType<typeof RecipeExplorerPageSearch>>();
const viewMode = ref<MiseRecipeViewMode>("cards");
const quickFilter = ref<MiseQuickFilter>(null);
const composerSearch = ref("");
const showAdvancedFilters = ref(false);
const wantToTryIds = ref<Set<string>>(new Set());

const searchQuery = computed(() => {
  return searchComponent.value?.passedQueryWithSeed || {};
});

function parseMinutes(val?: string | null): number {
  if (!val) return 9999;
  const h = /(\d+)\s*h/i.exec(val);
  const m = /(\d+)\s*m/i.exec(val);
  if (h || m) return (h ? Number(h[1]) * 60 : 0) + (m ? Number(m[1]) : 0);
  const n = /(\d+)/.exec(val);
  return n ? Number(n[1]) : 9999;
}

const displayedRecipes = computed(() => {
  let list = recipes.value || [];
  if (quickFilter.value === "want-to-try") {
    list = list.filter(r => r.id && wantToTryIds.value.has(r.id));
  }
  else if (quickFilter.value === "under30") {
    list = list.filter(r => parseMinutes(r.totalTime || r.performTime) <= 30);
  }
  else if (quickFilter.value === "top-rated") {
    list = list.filter(r => (r.rating || 0) >= 4);
  }
  const q = composerSearch.value.trim().toLowerCase();
  if (q) {
    const terms = q.split(/\s+/).filter(Boolean);
    list = list.filter((r) => {
      const hay = [
        r.name,
        r.description,
        ...(r.recipeCategory || []).map(c => c.name),
        ...(r.tags || []).map(t => t.name),
      ].filter(Boolean).join(" ").toLowerCase();
      return terms.every(t => hay.includes(t));
    });
  }
  return list;
});

async function loadWantToTry() {
  if (!auth.loggedIn.value) return;
  try {
    const items = await $fetch<Array<{ recipeId: string }>>("/api/households/self/want-to-try", {
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    wantToTryIds.value = new Set(items.map(i => i.recipeId));
  }
  catch {
    // Non-blocking if user is viewing public recipes
  }
}

async function addWantToTry(recipe: RecipeSummary) {
  if (!recipe.slug || !recipe.id || !auth.loggedIn.value) return;
  try {
    await $fetch(`/api/households/self/recipes/${recipe.slug}/want-to-try`, {
      method: "PUT",
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    const next = new Set(wantToTryIds.value);
    next.add(recipe.id);
    wantToTryIds.value = next;
  }
  catch {
    // Ignore errors silently
  }
}

async function toggleWantToTry(recipe: RecipeSummary) {
  if (!recipe.slug || !recipe.id || !auth.loggedIn.value) return;
  const isPresent = wantToTryIds.value.has(recipe.id);
  try {
    await $fetch(`/api/households/self/recipes/${recipe.slug}/want-to-try`, {
      method: isPresent ? "DELETE" : "PUT",
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    const next = new Set(wantToTryIds.value);
    if (isPresent) next.delete(recipe.id);
    else next.add(recipe.id);
    wantToTryIds.value = next;
  }
  catch {
    // Ignore errors silently
  }
}

onMounted(() => {
  loadWantToTry();
});

function onSearchReady() {
  ready.value = true;
}

function onItemSelected(item: any, urlPrefix: string) {
  showAdvancedFilters.value = true;
  searchComponent.value?.filterItems(item, urlPrefix);
}
</script>

<style scoped>
.mise-explorer-container {
  max-width: 1280px;
  margin: 0 auto;
  padding: 0 24px;
}

@media (max-width: 780px) {
  .mise-explorer-container {
    padding: 0 16px;
  }
}

.mise-advanced-filters {
  border: 1px solid var(--mise-border);
  border-radius: 10px;
  background: var(--mise-surface);
  padding: 12px 14px 0;
}

.mise-advanced-filters :deep(.search-container) {
  padding-bottom: 12px !important;
}

.mise-advanced-filters :deep(.search-box) {
  max-width: 100% !important;
  width: 100% !important;
  padding: 0 !important;
}
</style>
