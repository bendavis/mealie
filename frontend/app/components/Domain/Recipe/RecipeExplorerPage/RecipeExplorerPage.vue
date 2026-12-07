<template>
  <v-container
    fluid
    class="px-0"
  >
    <RecipeExplorerPageSearch
      ref="searchComponent"
      @ready="onSearchReady"
    />
    <v-divider />
    <v-container class="mt-4 px-md-6 pb-16">
      <RecipeAtMentionBar
        v-model:view-mode="viewMode"
        v-model:active-filter="quickFilter"
        :want-to-try-count="wantToTryIds.size"
      />

      <RecipeTableView
        v-if="ready && viewMode === 'table'"
        :recipes="displayedRecipes"
        :group-slug="groupSlug"
        :want-to-try-ids="wantToTryIds"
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
        class="mt-n2"
        :icon="$globals.icons.silverwareForkKnife"
        :title="$t('general.recipes')"
        :recipes="displayedRecipes"
        :query="searchQuery"
        disable-sort
        @item-selected="onItemSelected"
        @replace-recipes="replaceRecipes"
        @append-recipes="appendRecipes"
      />
    </v-container>
  </v-container>
</template>

<script setup lang="ts">
import RecipeExplorerPageSearch from "./RecipeExplorerPageParts/RecipeExplorerPageSearch.vue";
import RecipeAtMentionBar, { type MiseQuickFilter, type MiseRecipeViewMode } from "./RecipeExplorerPageParts/RecipeAtMentionBar.vue";
import RecipeTableView from "./RecipeExplorerPageParts/RecipeTableView.vue";
import RecipeSwipeDeck from "./RecipeExplorerPageParts/RecipeSwipeDeck.vue";
import { useLoggedInState } from "~/composables/use-logged-in-state";
import RecipeCardSection from "~/components/Domain/Recipe/RecipeCardSection.vue";
import { useLazyRecipes } from "~/composables/recipes";
import type { RecipeSummary } from "~/lib/api/types/recipe";

const auth = useMealieAuth();
const route = useRoute();
const { isOwnGroup } = useLoggedInState();
const groupSlug = computed(() => (route.params.groupSlug as string) || auth.user.value?.groupSlug || "");

const { recipes, appendRecipes, replaceRecipes } = useLazyRecipes(isOwnGroup.value ? null : groupSlug.value);

const ready = ref(false);
const searchComponent = ref<InstanceType<typeof RecipeExplorerPageSearch>>();
const viewMode = ref<MiseRecipeViewMode>("cards");
const quickFilter = ref<MiseQuickFilter>(null);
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
  const list = recipes.value || [];
  if (quickFilter.value === "want-to-try") {
    return list.filter(r => r.id && wantToTryIds.value.has(r.id));
  }
  if (quickFilter.value === "under30") {
    return list.filter(r => parseMinutes(r.totalTime || r.performTime) <= 30);
  }
  if (quickFilter.value === "top-rated") {
    return list.filter(r => (r.rating || 0) >= 4);
  }
  return list;
});

async function loadWantToTry() {
  if (!auth.isLoggedIn.value) return;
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
  if (!recipe.slug || !recipe.id || !auth.isLoggedIn.value) return;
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
  if (!recipe.slug || !recipe.id || !auth.isLoggedIn.value) return;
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
  searchComponent.value?.filterItems(item, urlPrefix);
}
</script>
