<template>
  <div class="mise-swipe-deck">
    <div
      v-if="currentRecipe"
      class="mise-swipe-card"
    >
      <div class="mise-swipe-media">
        <RecipeCardImage
          v-if="currentRecipe.id"
          :recipe-id="currentRecipe.id"
          :slug="currentRecipe.slug"
          :image-version="currentRecipe.image"
          large
          :height="320"
          :min-height="320"
        />
        <div class="mise-swipe-counter">
          {{ index + 1 }} / {{ recipes.length }}
        </div>
      </div>

      <div class="mise-swipe-body">
        <div class="d-flex align-center justify-space-between ga-2 mb-1">
          <h3 class="mise-swipe-title">
            {{ currentRecipe.name }}
          </h3>
          <span
            v-if="currentRecipe.totalTime"
            class="mise-swipe-time"
          >
            {{ currentRecipe.totalTime }}
          </span>
        </div>

        <p
          v-if="currentRecipe.description"
          class="mise-swipe-desc"
        >
          {{ currentRecipe.description }}
        </p>

        <div class="d-flex flex-wrap ga-1 mt-3">
          <span
            v-for="cat in (currentRecipe.recipeCategory || []).slice(0, 3)"
            :key="cat.id"
            class="mise-swipe-pill"
          >
            {{ cat.name }}
          </span>
          <span
            v-for="tag in (currentRecipe.tags || []).slice(0, 3)"
            :key="tag.id"
            class="mise-swipe-pill"
          >
            #{{ tag.name }}
          </span>
        </div>

        <div class="mise-swipe-actions mt-5">
          <v-btn
            variant="outlined"
            rounded="pill"
            size="large"
            prepend-icon="mdi-close"
            @click="pass"
          >
            Pass
          </v-btn>
          <v-btn
            variant="tonal"
            rounded="pill"
            size="large"
            prepend-icon="mdi-open-in-new"
            @click="openCurrent"
          >
            Open
          </v-btn>
          <v-btn
            color="primary"
            variant="flat"
            rounded="pill"
            size="large"
            prepend-icon="mdi-bookmark-plus"
            @click="wantToTry"
          >
            Want to Try
          </v-btn>
        </div>
      </div>
    </div>

    <div
      v-else
      class="mise-swipe-empty"
    >
      <v-icon
        size="42"
        color="primary"
        class="mb-2"
      >
        mdi-check-circle-outline
      </v-icon>
      <div class="text-subtitle-1 font-weight-semibold">
        You've reviewed all {{ recipes.length }} recipes in this filter
      </div>
      <v-btn
        class="mt-3"
        variant="outlined"
        size="small"
        @click="index = 0"
      >
        Start Over
      </v-btn>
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
}

const props = defineProps<Props>();

const emit = defineEmits<{
  "want-to-try": [recipe: RecipeSummary];
}>();

const router = useRouter();
const recipeTabs = useRecipeTabs();
const index = ref(0);

const currentRecipe = computed(() => props.recipes[index.value] || null);

watch(
  () => props.recipes.length,
  () => {
    if (index.value >= props.recipes.length) {
      index.value = 0;
    }
  },
);

function pass() {
  index.value += 1;
}

function wantToTry() {
  if (!currentRecipe.value) return;
  emit("want-to-try", currentRecipe.value);
  index.value += 1;
}

function openCurrent() {
  const recipe = currentRecipe.value;
  if (!recipe?.slug) return;
  const path = `/g/${props.groupSlug}/r/${recipe.slug}`;
  recipeTabs.openTab({
    slug: recipe.slug,
    name: recipe.name || recipe.slug,
    groupSlug: props.groupSlug,
    route: path,
  });
  router.push(path);
}

function onKeydown(e: KeyboardEvent) {
  if (e.target instanceof HTMLInputElement || e.target instanceof HTMLTextAreaElement) return;
  if (e.key === "ArrowLeft") {
    e.preventDefault();
    pass();
  }
  else if (e.key === "ArrowRight") {
    e.preventDefault();
    wantToTry();
  }
  else if (e.key === "ArrowUp") {
    e.preventDefault();
    openCurrent();
  }
}

onMounted(() => window.addEventListener("keydown", onKeydown));
onUnmounted(() => window.removeEventListener("keydown", onKeydown));
</script>

<style scoped>
.mise-swipe-deck {
  max-width: 520px;
  margin: 0 auto;
}

.mise-swipe-card {
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.12));
  border-radius: 14px;
  overflow: hidden;
  background: var(--mise-surface, #ffffff);
}

.mise-swipe-media {
  position: relative;
}

.mise-swipe-counter {
  position: absolute;
  top: 12px;
  right: 12px;
  padding: 4px 10px;
  border-radius: 999px;
  background: rgba(11, 13, 16, 0.72);
  color: #fff;
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
}

.mise-swipe-body {
  padding: 20px;
}

.mise-swipe-title {
  font-size: 20px;
  font-weight: 700;
  line-height: 1.25;
}

.mise-swipe-time {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 12px;
  color: var(--mise-text-muted, #64748b);
  white-space: nowrap;
}

.mise-swipe-desc {
  font-size: 14px;
  color: var(--mise-text-muted, #64748b);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
  margin-top: 6px;
}

.mise-swipe-pill {
  padding: 2px 9px;
  border-radius: 999px;
  font-size: 11px;
  background: var(--mise-surface-2, #f1f5f9);
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
}

.mise-swipe-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}

.mise-swipe-empty {
  text-align: center;
  padding: 48px 20px;
  border: 1px dashed var(--mise-border, rgba(15, 23, 42, 0.16));
  border-radius: 14px;
  background: var(--mise-surface, #ffffff);
}
</style>
