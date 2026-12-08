<template>
  <div class="mise-swipe-layout">
    <div class="mise-swipe-stage">
      <div
        v-if="currentRecipe"
        class="mise-swipe-card"
        :class="{ 'mise-swipe-card--dragging': dragging }"
        :style="dragStyle"
        @dragstart.prevent
        @pointerdown="onPointerDown"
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
          <div
            v-if="dragDelta > 45"
            class="mise-swipe-stamp mise-swipe-stamp--keep"
          >
            WANT TO TRY
          </div>
          <div
            v-else-if="dragDelta < -45"
            class="mise-swipe-stamp mise-swipe-stamp--pass"
          >
            PASS
          </div>
          <div class="mise-swipe-counter">
            {{ index + 1 }} / {{ recipes.length }}
          </div>
        </div>

        <div class="mise-swipe-body">
          <div class="d-flex align-start justify-space-between ga-2 mb-1">
            <NuxtLink
              :to="`/g/${groupSlug}/r/${currentRecipe.slug}`"
              class="mise-swipe-title"
            >
              {{ currentRecipe.name }}
            </NuxtLink>
            <div class="mise-swipe-meta">
              <span
                v-if="currentRecipe.totalTime"
                class="mise-swipe-time"
              >
                {{ currentRecipe.totalTime }}
              </span>
              <span
                v-if="macroBadge"
                class="mise-swipe-macro"
              >
                {{ macroBadge }}
              </span>
            </div>
          </div>

          <p
            v-if="currentRecipe.description"
            class="mise-swipe-desc"
          >
            {{ currentRecipe.description }}
          </p>

          <div
            v-if="currentIngredients.length > 0 || loadingCurrentDetail"
            class="mise-swipe-ingredients mt-3"
          >
            <div class="mise-swipe-ing-label">
              INGREDIENTS<span v-if="currentIngredients.length"> ({{ currentIngredients.length }})</span>
            </div>
            <div
              v-if="currentIngredients.length > 0"
              class="d-flex flex-wrap ga-1 mt-1"
            >
              <span
                v-for="(ing, idx) in currentIngredients.slice(0, 8)"
                :key="idx"
                class="mise-ing-chip"
              >
                {{ ing }}
              </span>
              <span
                v-if="currentIngredients.length > 8"
                class="mise-ing-chip mise-ing-chip--more"
              >
                +{{ currentIngredients.length - 8 }} more
              </span>
            </div>
            <div
              v-else
              class="mise-swipe-ing-loading mt-1"
            >
              Loading ingredients…
            </div>
          </div>

          <div
            v-if="(currentRecipe.recipeCategory || []).length || (currentRecipe.tags || []).length"
            class="d-flex flex-wrap ga-1 mt-3"
          >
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

          <div
            v-if="toastMsg"
            class="mise-swipe-toast mt-3"
          >
            {{ toastMsg }}
          </div>

          <div class="mise-swipe-actions mt-5">
            <v-btn
              variant="outlined"
              rounded="pill"
              size="small"
              icon
              :disabled="history.length === 0"
              aria-label="Undo last swipe"
              @click="undo"
            >
              <v-icon size="18">
                {{ $miseIcons.undo }}
              </v-icon>
            </v-btn>
            <v-btn
              variant="outlined"
              rounded="pill"
              :prepend-icon="$miseIcons.close"
              @click="pass"
            >
              Pass
            </v-btn>
            <v-btn
              variant="tonal"
              rounded="pill"
              :prepend-icon="$miseIcons.calendarPlus"
              @click="scheduleTonight"
            >
              Tonight
            </v-btn>
            <v-btn
              color="primary"
              variant="flat"
              rounded="pill"
              :prepend-icon="$miseIcons.bookmarkPlus"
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
          {{ $miseIcons.checkCircleOutline }}
        </v-icon>
        <div class="text-subtitle-1 font-weight-semibold">
          You've reviewed all {{ recipes.length }} recipes in this filter
        </div>
        <v-btn
          class="mt-3"
          variant="outlined"
          size="small"
          @click="index = 0; history = []"
        >
          Start Over
        </v-btn>
      </div>
    </div>

    <!-- Right Rail on Desktop / Below on Mobile: Queued to Plan with Thumbnails -->
    <aside class="mise-swipe-queue">
      <div class="d-flex align-center justify-space-between ga-2 mb-3">
        <span class="mise-queue-label">QUEUED TO PLAN ({{ sessionQueued.length }})</span>
        <v-btn
          v-if="sessionQueued.length > 0"
          color="primary"
          variant="tonal"
          size="x-small"
          to="/household/mealplan/planner"
        >
          Assign Dates →
        </v-btn>
      </div>

      <div
        v-if="sessionQueued.length === 0"
        class="mise-swipe-queue-empty"
      >
        Swipe right (or press <code>→</code>) on dishes you want to make this week. They'll stack here with photos ready to slot into your Meal Planner.
      </div>

      <div
        v-else
        class="mise-swipe-queue-list"
      >
        <div
          v-for="rec in sessionQueued"
          :key="rec.id"
          class="mise-swipe-queue-row"
        >
          <div class="mise-swipe-queue-thumb">
            <RecipeCardImage
              v-if="rec.id"
              :recipe-id="rec.id"
              :slug="rec.slug"
              :image-version="rec.image"
              tiny
              :height="38"
              :min-height="38"
            />
          </div>
          <div class="min-w-0 flex-1">
            <NuxtLink
              :to="`/g/${groupSlug}/r/${rec.slug}`"
              class="mise-swipe-queue-title text-truncate d-block"
            >
              {{ rec.name }}
            </NuxtLink>
            <div
              v-if="rec.totalTime"
              class="mise-swipe-queue-time"
            >
              {{ rec.totalTime }}
            </div>
          </div>
          <button
            type="button"
            class="mise-swipe-queue-rm"
            aria-label="Remove from queue"
            @click="removeQueued(rec)"
          >
            ×
          </button>
        </div>
      </div>
    </aside>
  </div>
</template>

<script setup lang="ts">
import RecipeCardImage from "~/components/Domain/Recipe/RecipeCardImage.vue";
import type { Recipe, RecipeSummary } from "~/lib/api/types/recipe";

interface Props {
  recipes: RecipeSummary[];
  groupSlug: string;
}

const props = defineProps<Props>();

const emit = defineEmits<{
  "want-to-try": [recipe: RecipeSummary];
}>();

const auth = useMealieAuth();
const index = ref(0);
const history = ref<number[]>([]);
const sessionQueued = ref<RecipeSummary[]>([]);
const toastMsg = ref("");

// Background prefetch cache for full recipe details (ingredients + nutrition)
const detailCache = ref<Record<string, Recipe>>({});
const inFlightSlugs = new Set<string>();

// Pointer drag state
const dragging = ref(false);
const dragStartX = ref(0);
const dragDelta = ref(0);

const currentRecipe = computed(() => props.recipes[index.value] || null);

const currentDetail = computed(() => {
  const slug = currentRecipe.value?.slug;
  return slug ? detailCache.value[slug] || null : null;
});

const loadingCurrentDetail = computed(() => {
  const slug = currentRecipe.value?.slug;
  return Boolean(slug && !detailCache.value[slug]);
});

const currentIngredients = computed<string[]>(() => {
  const list = currentDetail.value?.recipeIngredient || [];
  const items: string[] = [];
  for (const ing of list) {
    const label = (ing.food?.name || ing.display || ing.note || "").trim();
    if (label) items.push(label);
  }
  return items;
});

function formatNum(val?: string | number | null): string | null {
  if (val === null || val === undefined || val === "") return null;
  const match = String(val).match(/\d+(?:\.\d+)?/);
  if (!match) return null;
  return String(Math.round(Number(match[0])));
}

const macroBadge = computed(() => {
  const nut = currentRecipe.value?.nutrition || currentDetail.value?.nutrition;
  if (!nut) return "";
  const cal = formatNum(nut.calories);
  const pro = formatNum(nut.proteinContent);
  const parts: string[] = [];
  if (cal) parts.push(`${cal} kcal`);
  if (pro) parts.push(`${pro}g P`);
  return parts.join(" · ");
});

async function prefetchSlug(slug: string | null | undefined) {
  if (!slug || detailCache.value[slug] || inFlightSlugs.has(slug)) return;
  inFlightSlugs.add(slug);
  try {
    const data = await $fetch<Recipe>(`/api/recipes/${slug}`, {
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    if (data) {
      detailCache.value = { ...detailCache.value, [slug]: data };
    }
  }
  catch {
    // Non-blocking
  }
  finally {
    inFlightSlugs.delete(slug);
  }
}

watch(
  [index, () => props.recipes],
  () => {
    for (let offset = 0; offset <= 2; offset += 1) {
      const target = props.recipes[index.value + offset];
      if (target?.slug) {
        void prefetchSlug(target.slug);
      }
    }
  },
  { immediate: true },
);

const dragStyle = computed(() => {
  if (!dragDelta.value) return {};
  const rot = Math.max(-12, Math.min(12, dragDelta.value / 18));
  return {
    transform: `translateX(${dragDelta.value}px) rotate(${rot}deg)`,
    transition: dragging.value ? "none" : "transform 180ms ease",
  };
});

watch(
  () => props.recipes.length,
  () => {
    if (index.value >= props.recipes.length) {
      index.value = 0;
    }
  },
);

function flashToast(msg: string) {
  toastMsg.value = msg;
  setTimeout(() => {
    if (toastMsg.value === msg) toastMsg.value = "";
  }, 2000);
}

function advance() {
  history.value = [...history.value, index.value];
  index.value += 1;
}

function undo() {
  if (!history.value.length) return;
  const prev = history.value[history.value.length - 1]!;
  history.value = history.value.slice(0, -1);
  index.value = prev;
}

function pass() {
  advance();
}

function wantToTry() {
  if (!currentRecipe.value) return;
  const rec = currentRecipe.value;
  emit("want-to-try", rec);
  if (!sessionQueued.value.some(r => r.id === rec.id)) {
    sessionQueued.value = [rec, ...sessionQueued.value];
  }
  flashToast(`Queued "${rec.name}" — assign a day in Meal Planner!`);
  advance();
}

async function removeQueued(rec: RecipeSummary) {
  sessionQueued.value = sessionQueued.value.filter(r => r.id !== rec.id);
  if (!rec.slug || !auth.loggedIn.value) return;
  try {
    await $fetch(`/api/households/self/recipes/${rec.slug}/want-to-try`, {
      method: "DELETE",
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
  }
  catch {
    // Non-blocking
  }
}

async function scheduleTonight() {
  const recipe = currentRecipe.value;
  if (!recipe?.id || !auth.loggedIn.value) return;
  try {
    const todayIso = new Date().toISOString().slice(0, 10);
    await $fetch("/api/households/mealplans", {
      method: "POST",
      body: { date: todayIso, entryType: "dinner", recipeId: recipe.id },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    flashToast(`Scheduled "${recipe.name}" for tonight's dinner!`);
    advance();
  }
  catch {
    flashToast("Could not schedule for tonight.");
  }
}

function onPointerDown(e: PointerEvent) {
  if (e.button !== 0 && e.pointerType === "mouse") return;
  if ((e.target as HTMLElement)?.closest("button, a, input")) return;
  dragging.value = true;
  dragStartX.value = e.clientX;
  dragDelta.value = 0;
  window.addEventListener("pointermove", onPointerMove);
  window.addEventListener("pointerup", onPointerUp);
  window.addEventListener("pointercancel", onPointerUp);
}

function onPointerMove(e: PointerEvent) {
  if (!dragging.value) return;
  dragDelta.value = e.clientX - dragStartX.value;
}

function detachPointerListeners() {
  window.removeEventListener("pointermove", onPointerMove);
  window.removeEventListener("pointerup", onPointerUp);
  window.removeEventListener("pointercancel", onPointerUp);
}

function onPointerUp() {
  if (!dragging.value) return;
  dragging.value = false;
  detachPointerListeners();
  const delta = dragDelta.value;
  dragDelta.value = 0;
  if (delta > 90) {
    wantToTry();
  }
  else if (delta < -90) {
    pass();
  }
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
    scheduleTonight();
  }
  else if (e.key.toLowerCase() === "z" && (e.metaKey || e.ctrlKey)) {
    e.preventDefault();
    undo();
  }
}

onMounted(() => window.addEventListener("keydown", onKeydown));
onUnmounted(() => {
  window.removeEventListener("keydown", onKeydown);
  detachPointerListeners();
});
</script>

<style scoped>
.mise-swipe-layout {
  display: grid;
  grid-template-columns: minmax(0, 520px) minmax(280px, 1fr);
  gap: 20px;
  align-items: start;
  max-width: 980px;
  margin: 0 auto;
  user-select: none;
}

@media (max-width: 860px) {
  .mise-swipe-layout {
    grid-template-columns: 1fr;
    max-width: 520px;
  }
}

.mise-swipe-stage {
  min-width: 0;
}

.mise-swipe-card {
  border: 1px solid var(--mise-border);
  border-radius: 14px;
  overflow: hidden;
  background: var(--mise-surface);
  touch-action: pan-y;
  cursor: grab;
}

.mise-swipe-card--dragging {
  cursor: grabbing;
}

.mise-swipe-card :deep(img) {
  -webkit-user-drag: none;
  pointer-events: none;
}

.mise-swipe-media {
  position: relative;
}

.mise-swipe-stamp {
  position: absolute;
  top: 22px;
  padding: 5px 12px;
  border-radius: 8px;
  font-family: var(--mise-mono);
  font-size: 13px;
  font-weight: 800;
  letter-spacing: 0.08em;
  border: 2px solid currentColor;
}

.mise-swipe-stamp--keep {
  left: 18px;
  color: var(--mise-green);
  background: rgba(255, 255, 255, 0.9);
  transform: rotate(-10deg);
}

.mise-swipe-stamp--pass {
  right: 18px;
  color: #dc2626;
  background: rgba(255, 255, 255, 0.9);
  transform: rotate(10deg);
}

.mise-swipe-counter {
  position: absolute;
  top: 12px;
  right: 12px;
  padding: 4px 10px;
  border-radius: 999px;
  background: rgba(11, 13, 16, 0.72);
  color: #fff;
  font-family: var(--mise-mono);
  font-size: 11px;
}

.mise-swipe-body {
  padding: 20px;
}

.mise-swipe-title {
  font-size: 20px;
  font-weight: 700;
  line-height: 1.25;
  color: var(--mise-text);
  text-decoration: none;
}

.mise-swipe-title:hover {
  color: var(--mise-accent);
}

.mise-swipe-meta {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  flex-shrink: 0;
}

.mise-swipe-time {
  font-family: var(--mise-mono);
  font-size: 12px;
  color: var(--mise-text-muted);
  white-space: nowrap;
}

.mise-swipe-macro {
  font-family: var(--mise-mono);
  font-size: 11px;
  font-weight: 600;
  color: var(--mise-accent);
  white-space: nowrap;
}

.mise-swipe-ingredients {
  padding-top: 8px;
  border-top: 1px solid var(--mise-border);
}

.mise-swipe-ing-label {
  font-family: var(--mise-mono);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--mise-text-faint);
}

.mise-ing-chip {
  padding: 2px 8px;
  border-radius: 6px;
  font-size: 11.5px;
  line-height: 1.35;
  color: var(--mise-text);
  background: var(--mise-bg);
  border: 1px solid var(--mise-border);
  max-width: 190px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.mise-ing-chip--more {
  font-family: var(--mise-mono);
  font-size: 11px;
  color: var(--mise-text-muted);
  background: transparent;
  border-style: dashed;
}

.mise-swipe-ing-loading {
  font-size: 12px;
  color: var(--mise-text-faint);
}

.mise-swipe-desc {
  font-size: 14px;
  color: var(--mise-text-muted);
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
  background: var(--mise-surface-2);
  border: 1px solid var(--mise-border);
}

.mise-swipe-toast {
  padding: 7px 12px;
  border-radius: 8px;
  font-size: 12.5px;
  font-weight: 600;
  background: var(--mise-primary-soft);
  color: var(--mise-primary);
}

.mise-swipe-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.mise-swipe-empty {
  text-align: center;
  padding: 48px 20px;
  border: 1px dashed var(--mise-border-strong);
  border-radius: 14px;
  background: var(--mise-surface);
}

.mise-swipe-queue {
  padding: 14px 16px;
  border-radius: 12px;
  border: 1px solid var(--mise-border);
  background: var(--mise-surface);
}

.mise-swipe-queue-empty {
  font-size: 13px;
  line-height: 1.5;
  color: var(--mise-text-muted);
  padding: 12px 0;
}

.mise-swipe-queue-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 460px;
  overflow-y: auto;
}

.mise-swipe-queue-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 6px 8px;
  border-radius: 8px;
  background: var(--mise-bg);
  border: 1px solid var(--mise-border);
}

.mise-swipe-queue-thumb {
  width: 38px;
  height: 38px;
  border-radius: 6px;
  overflow: hidden;
  flex-shrink: 0;
}

.mise-swipe-queue-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--mise-text);
  text-decoration: none;
}

.mise-swipe-queue-title:hover {
  color: var(--mise-accent);
}

.mise-swipe-queue-time {
  font-family: var(--mise-mono);
  font-size: 11px;
  color: var(--mise-text-faint);
}

.mise-swipe-queue-rm {
  border: none;
  background: transparent;
  color: var(--mise-text-faint);
  font-size: 16px;
  cursor: pointer;
  padding: 2px 6px;
}

.mise-swipe-queue-rm:hover {
  color: var(--mise-accent);
}

.mise-queue-label {
  font-family: var(--mise-mono);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--mise-accent);
}
</style>
