<template>
  <div class="mise-table-wrap">
    <!-- Desktop Sortable Table -->
    <div class="mise-desktop-table d-none d-md-block">
      <table class="mise-table">
        <thead>
          <tr>
            <th
              class="mise-th mise-th--sortable"
              @click="toggleSort('name')"
            >
              Recipe
              <span
                v-if="sortKey === 'name'"
                class="mise-sort-arrow"
              >{{ sortDir === 'asc' ? '↑' : '↓' }}</span>
            </th>
            <th
              class="mise-th mise-th--sortable"
              @click="toggleSort('category')"
            >
              Category
              <span
                v-if="sortKey === 'category'"
                class="mise-sort-arrow"
              >{{ sortDir === 'asc' ? '↑' : '↓' }}</span>
            </th>
            <th
              class="mise-th mise-th--sortable"
              @click="toggleSort('protein')"
            >
              Protein
              <span
                v-if="sortKey === 'protein'"
                class="mise-sort-arrow"
              >{{ sortDir === 'asc' ? '↑' : '↓' }}</span>
            </th>
            <th
              class="mise-th mise-th--sortable"
              @click="toggleSort('calories')"
            >
              Calories
              <span
                v-if="sortKey === 'calories'"
                class="mise-sort-arrow"
              >{{ sortDir === 'asc' ? '↑' : '↓' }}</span>
            </th>
            <th
              class="mise-th mise-th--sortable"
              @click="toggleSort('time')"
            >
              Time
              <span
                v-if="sortKey === 'time'"
                class="mise-sort-arrow"
              >{{ sortDir === 'asc' ? '↑' : '↓' }}</span>
            </th>
            <th
              class="mise-th mise-th--sortable"
              @click="toggleSort('rating')"
            >
              Rating
              <span
                v-if="sortKey === 'rating'"
                class="mise-sort-arrow"
              >{{ sortDir === 'asc' ? '↑' : '↓' }}</span>
            </th>
            <th class="mise-th text-right">
              Actions
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="recipe in sortedRecipes"
            :key="recipe.id"
            class="mise-tr"
            @click="openRecipe(recipe)"
          >
            <td class="mise-td">
              <div class="d-flex align-center ga-3">
                <div class="mise-thumb">
                  <RecipeCardImage
                    v-if="recipe.id"
                    :recipe-id="recipe.id"
                    :slug="recipe.slug"
                    :image-version="recipe.image"
                    tiny
                    :height="36"
                    :min-height="36"
                  />
                </div>
                <div class="min-w-0">
                  <div class="mise-recipe-name text-truncate">
                    {{ recipe.name }}
                  </div>
                  <div
                    v-if="recipe.description"
                    class="mise-recipe-sub text-truncate"
                  >
                    {{ recipe.description }}
                  </div>
                </div>
              </div>
            </td>
            <td class="mise-td">
              <span
                v-if="recipe.recipeCategory?.[0]"
                class="mise-cat-pill"
              >
                {{ recipe.recipeCategory[0].name }}
              </span>
              <span
                v-else
                class="mise-muted"
              >—</span>
            </td>
            <td class="mise-td mise-mono">
              <span
                v-if="getProtein(recipe)"
                class="mise-protein-val"
              >{{ getProtein(recipe) }}g</span>
              <span
                v-else
                class="mise-muted"
              >—</span>
            </td>
            <td class="mise-td mise-mono">
              <span v-if="getCalories(recipe)">{{ getCalories(recipe) }}</span>
              <span
                v-else
                class="mise-muted"
              >—</span>
            </td>
            <td class="mise-td mise-mono">
              {{ recipe.totalTime || recipe.performTime || "—" }}
            </td>
            <td class="mise-td mise-mono">
              <span v-if="recipe.rating">★ {{ recipe.rating }}</span>
              <span
                v-else
                class="mise-muted"
              >—</span>
            </td>
            <td
              class="mise-td text-right"
              @click.stop
            >
              <v-btn
                size="x-small"
                variant="text"
                :color="wantToTryIds.has(recipe.id || '') ? 'primary' : undefined"
                :aria-label="`Bookmark ${recipe.name} to Want to Try`"
                @click="$emit('toggle-want-to-try', recipe)"
              >
                <v-icon size="16">
                  {{ wantToTryIds.has(recipe.id || "") ? $miseIcons.bookmark : $miseIcons.bookmarkOutline }}
                </v-icon>
              </v-btn>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <!-- Mobile Compact List (<= 780px, zero horizontal scroll) -->
    <div class="mise-mobile-list d-md-none">
      <div
        v-for="recipe in sortedRecipes"
        :key="recipe.id"
        class="mise-mobile-row"
        @click="openRecipe(recipe)"
      >
        <div class="mise-mobile-thumb">
          <RecipeCardImage
            v-if="recipe.id"
            :recipe-id="recipe.id"
            :slug="recipe.slug"
            :image-version="recipe.image"
            tiny
            :height="44"
            :min-height="44"
          />
        </div>
        <div class="mise-mobile-body">
          <div class="mise-recipe-name text-truncate">
            {{ recipe.name }}
          </div>
          <div class="mise-mobile-meta">
            <span
              v-if="recipe.recipeCategory?.[0]"
              class="mise-cat-pill"
            >
              {{ recipe.recipeCategory[0].name }}
            </span>
            <span
              v-if="recipe.totalTime"
              class="mise-mono"
            >{{ recipe.totalTime }}</span>
            <span
              v-if="recipe.rating"
              class="mise-mono"
            >★ {{ recipe.rating }}</span>
          </div>
        </div>
        <v-btn
          icon
          size="x-small"
          variant="text"
          :color="wantToTryIds.has(recipe.id || '') ? 'primary' : undefined"
          @click.stop="$emit('toggle-want-to-try', recipe)"
        >
          <v-icon size="18">
            {{ wantToTryIds.has(recipe.id || "") ? $miseIcons.bookmark : $miseIcons.bookmarkOutline }}
          </v-icon>
        </v-btn>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import RecipeCardImage from "~/components/Domain/Recipe/RecipeCardImage.vue";
import { useRecipeTabs } from "~/composables/use-recipe-tabs";
import type { RecipeSummary } from "~/lib/api/types/recipe";

interface Props {
  recipes: RecipeSummary[];
  groupSlug: string;
  wantToTryIds?: Set<string>;
}

const props = withDefaults(defineProps<Props>(), {
  wantToTryIds: () => new Set<string>(),
});

defineEmits<{
  "toggle-want-to-try": [recipe: RecipeSummary];
}>();

const router = useRouter();
const recipeTabs = useRecipeTabs();

type SortKey = "name" | "category" | "protein" | "calories" | "time" | "rating";
const sortKey = ref<SortKey>("name");
const sortDir = ref<"asc" | "desc">("asc");

function parseNum(val?: string | number | null): number {
  if (typeof val === "number") return val;
  if (!val) return 0;
  const m = /(\d+(?:\.\d+)?)/.exec(String(val));
  return m ? Number(m[1]) : 0;
}

function getProtein(recipe: RecipeSummary): number {
  return Math.round(parseNum((recipe as any).nutrition?.proteinContent));
}

function getCalories(recipe: RecipeSummary): number {
  return Math.round(parseNum((recipe as any).nutrition?.calories));
}

function toggleSort(key: SortKey) {
  if (sortKey.value === key) {
    sortDir.value = sortDir.value === "asc" ? "desc" : "asc";
  }
  else {
    sortKey.value = key;
    sortDir.value = key === "rating" || key === "protein" ? "desc" : "asc";
  }
}

function parseMinutes(val?: string | null): number {
  if (!val) return 9999;
  const h = /(\d+)\s*h/i.exec(val);
  const m = /(\d+)\s*m/i.exec(val);
  if (h || m) return (h ? Number(h[1]) * 60 : 0) + (m ? Number(m[1]) : 0);
  const n = /(\d+)/.exec(val);
  return n ? Number(n[1]) : 9999;
}

const sortedRecipes = computed(() => {
  const arr = [...props.recipes];
  const dir = sortDir.value === "asc" ? 1 : -1;
  arr.sort((a, b) => {
    if (sortKey.value === "name") {
      return (a.name || "").localeCompare(b.name || "") * dir;
    }
    if (sortKey.value === "category") {
      return (a.recipeCategory?.[0]?.name || "zzz").localeCompare(b.recipeCategory?.[0]?.name || "zzz") * dir;
    }
    if (sortKey.value === "protein") {
      return (getProtein(a) - getProtein(b)) * dir;
    }
    if (sortKey.value === "calories") {
      return (getCalories(a) - getCalories(b)) * dir;
    }
    if (sortKey.value === "time") {
      return (parseMinutes(a.totalTime) - parseMinutes(b.totalTime)) * dir;
    }
    return ((a.rating || 0) - (b.rating || 0)) * dir;
  });
  return arr;
});

function openRecipe(recipe: RecipeSummary) {
  if (!recipe.slug) return;
  const path = `/g/${props.groupSlug}/r/${recipe.slug}`;
  recipeTabs.openTab({
    slug: recipe.slug,
    name: recipe.name || recipe.slug,
    groupSlug: props.groupSlug,
    route: path,
  });
  router.push(path);
}
</script>

<style scoped>
.mise-table-wrap {
  width: 100%;
  overflow: hidden;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  border-radius: 10px;
  background: var(--mise-surface, #ffffff);
}

.mise-table {
  width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
}

.mise-th {
  padding: 10px 14px;
  text-align: left;
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  font-weight: 600;
  text-transform: uppercase;
  letter-spacing: 0.05em;
  color: var(--mise-text-muted, #64748b);
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  background: var(--mise-surface-2, #f8fafc);
}

.mise-th--sortable {
  cursor: pointer;
  user-select: none;
}

.mise-th:first-child {
  width: 36%;
}

.mise-protein-val {
  color: var(--mise-green);
  font-weight: 600;
}

.mise-tr {
  cursor: pointer;
  transition: background-color 120ms ease;
}

.mise-tr:hover {
  background: var(--mise-surface-2, #f8fafc);
}

.mise-td {
  padding: 10px 14px;
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
  vertical-align: middle;
}

.mise-tr:last-child .mise-td {
  border-bottom: none;
}

.mise-thumb {
  width: 36px;
  height: 36px;
  border-radius: 6px;
  overflow: hidden;
  flex-shrink: 0;
}

.mise-recipe-name {
  font-weight: 600;
  font-size: 14px;
  color: var(--mise-text, #0f172a);
}

.mise-recipe-sub {
  font-size: 12px;
  color: var(--mise-text-muted, #64748b);
  max-width: 340px;
}

.mise-cat-pill {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 500;
  background: var(--mise-surface-2, #f1f5f9);
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  color: var(--mise-text-muted, #475569);
}

.mise-mono {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 12px;
}

.mise-muted {
  color: var(--mise-text-muted, #94a3b8);
}

.mise-mobile-list {
  display: flex;
  flex-direction: column;
}

.mise-mobile-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
  cursor: pointer;
}

.mise-mobile-row:last-child {
  border-bottom: none;
}

.mise-mobile-thumb {
  width: 44px;
  height: 44px;
  border-radius: 8px;
  overflow: hidden;
  flex-shrink: 0;
}

.mise-mobile-body {
  flex: 1;
  min-width: 0;
}

.mise-mobile-meta {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 3px;
  flex-wrap: wrap;
}
</style>
