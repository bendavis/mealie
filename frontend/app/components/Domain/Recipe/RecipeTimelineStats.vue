<template>
  <div
    v-if="stats"
    class="mise-timeline-stats mb-6"
  >
    <!-- Top 4 Culinary Analytics KPIs (Variety, Coverage, Cost, Macros) -->
    <div class="mise-stats-kpis">
      <div class="mise-stat-card">
        <div class="mise-stat-label">
          LIBRARY COVERAGE
        </div>
        <div class="mise-stat-val">
          {{ stats.libraryCoveragePct }}%
        </div>
        <div class="mise-stat-sub">
          {{ stats.uniqueRecipesCooked }} / {{ stats.totalLibraryRecipes }} dishes tried
        </div>
      </div>

      <div class="mise-stat-card">
        <div class="mise-stat-label">
          VARIETY SCORE
        </div>
        <div class="mise-stat-val">
          {{ stats.varietyScorePct }}%
        </div>
        <div class="mise-stat-sub">
          {{ stats.varietyScorePct >= 70 ? "High exploration" : "Comfort rotation" }}
        </div>
      </div>

      <div class="mise-stat-card">
        <div class="mise-stat-label">
          AVG COST / SERVING
        </div>
        <div class="mise-stat-val mise-stat-val--accent">
          ${{ stats.avgCostPerServingUsd.toFixed(2) }}
        </div>
        <div class="mise-stat-sub">
          Est. ${{ Math.round(stats.estimatedSavedUsd) }} saved YTD
        </div>
      </div>

      <div class="mise-stat-card">
        <div class="mise-stat-label">
          AVG MACROS / SERVING
        </div>
        <div class="mise-stat-val">
          {{ stats.avgCaloriesPerServing ? `${stats.avgCaloriesPerServing} kcal` : "—" }}
        </div>
        <div class="mise-stat-sub">
          {{ stats.avgProteinG ? `${stats.avgProteinG}g avg protein` : "Add nutrition to track" }}
        </div>
      </div>
    </div>

    <!-- Middle Row: Cuisine/Category Mix + Most-Used Ingredients -->
    <div class="mise-stats-grid mt-3">
      <div class="mise-stats-panel">
        <div class="mise-stat-label mb-3">
          CUISINE & CATEGORY MIX
        </div>
        <div
          v-if="stats.categoryBreakdown.length === 0"
          class="text-caption text-medium-emphasis"
        >
          Tag recipes with categories to see what you're eating most.
        </div>
        <div
          v-for="cat in stats.categoryBreakdown"
          :key="cat.name"
          class="mise-bar-row"
        >
          <div class="d-flex justify-space-between text-caption mb-1">
            <span class="font-weight-medium">{{ cat.name }}</span>
            <span class="mise-mono text-medium-emphasis">{{ cat.pct }}% ({{ cat.count }})</span>
          </div>
          <div class="mise-bar-track">
            <div
              class="mise-bar-fill"
              :style="{ width: `${Math.max(4, cat.pct)}%` }"
            />
          </div>
        </div>
      </div>

      <div class="mise-stats-panel">
        <div class="mise-stat-label mb-3">
          MOST-USED INGREDIENTS
        </div>
        <div
          v-if="stats.topIngredients.length === 0"
          class="text-caption text-medium-emphasis"
        >
          Parse recipe ingredients to track which staples you burn through fastest.
        </div>
        <div class="d-flex flex-wrap ga-2">
          <span
            v-for="ing in stats.topIngredients"
            :key="ing.name"
            class="mise-ing-pill"
          >
            {{ ing.name }}
            <strong class="mise-mono">{{ ing.count }}×</strong>
          </span>
        </div>
      </div>
    </div>

    <!-- Lower Row: Rotation Hall of Fame + Cook Notes & Tasting Log -->
    <div class="mise-stats-grid mt-3">
      <div class="mise-stats-panel">
        <div class="mise-stat-label mb-2">
          ROTATION HALL OF FAME
        </div>
        <div
          v-if="stats.topRecipes.length === 0"
          class="text-caption text-medium-emphasis"
        >
          Mark meals as Cooked on the planner to build your go-to rotation.
        </div>
        <div
          v-for="rec in stats.topRecipes.slice(0, 5)"
          :key="rec.slug"
          class="mise-hof-row"
        >
          <NuxtLink
            :to="`/g/${groupSlug}/r/${rec.slug}`"
            class="mise-hof-link text-truncate"
          >
            {{ rec.name }}
          </NuxtLink>
          <span class="mise-hof-count">{{ rec.cookCount }}×</span>
        </div>
      </div>

      <div class="mise-stats-panel">
        <div class="mise-stat-label mb-2">
          COOK NOTES & TASTING LOG
        </div>
        <div
          v-if="stats.recentNotes.length === 0"
          class="text-caption text-medium-emphasis"
        >
          Leave quick notes when checking off cooked meals to track your tweaks over time.
        </div>
        <div
          v-for="(item, idx) in stats.recentNotes"
          :key="idx"
          class="mise-note-row"
        >
          <div class="d-flex justify-space-between align-center ga-2">
            <NuxtLink
              :to="`/g/${groupSlug}/r/${item.recipeSlug}`"
              class="mise-hof-link text-truncate"
            >
              {{ item.recipeName }}
            </NuxtLink>
            <span class="mise-hof-count">{{ item.dateIso }}</span>
          </div>
          <div class="mise-note-text">
            "{{ item.note }}"
          </div>
        </div>
      </div>
    </div>

    <!-- Dust Off Tonight? Overdue High-Rated Recipes -->
    <div
      v-if="stats.overdueRecipes.length"
      class="mise-stats-panel mt-3"
    >
      <div class="mise-stat-label mb-2">
        DUST OFF TONIGHT? (FAVORITES YOU HAVEN'T MADE RECENTLY)
      </div>
      <div class="d-flex flex-wrap ga-2">
        <div
          v-for="ov in stats.overdueRecipes.slice(0, 4)"
          :key="ov.slug"
          class="mise-overdue-chip"
        >
          <NuxtLink
            :to="`/g/${groupSlug}/r/${ov.slug}`"
            class="mise-hof-link"
          >
            {{ ov.name }}
          </NuxtLink>
          <span class="mise-hof-count">{{ ov.daysSinceMade }}d ago</span>
          <v-btn
            size="x-small"
            variant="tonal"
            color="primary"
            :disabled="plannedIds.has(ov.recipeId)"
            @click="planTonight(ov.recipeId)"
          >
            {{ plannedIds.has(ov.recipeId) ? "Planned ✓" : "Plan Tonight" }}
          </v-btn>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
interface TimelineStats {
  mealsCookedYtd: number;
  estimatedSavedUsd: number;
  uniqueRecipesCooked: number;
  totalLibraryRecipes: number;
  libraryCoveragePct: number;
  varietyScorePct: number;
  avgCostPerServingUsd: number;
  avgCaloriesPerServing: number;
  avgProteinG: number;
  categoryBreakdown: Array<{ name: string; count: number; pct: number }>;
  topIngredients: Array<{ name: string; count: number }>;
  recentNotes: Array<{ recipeSlug: string; recipeName: string; note: string; dateIso: string; rating?: number | null }>;
  topRecipes: Array<{ recipeId: string; slug: string; name: string; cookCount: number }>;
  overdueRecipes: Array<{ recipeId: string; slug: string; name: string; daysSinceMade: number }>;
}

const auth = useMealieAuth();
const route = useRoute();
const groupSlug = computed(() => (route.params.groupSlug as string) || auth.user.value?.groupSlug || "home");
const stats = ref<TimelineStats | null>(null);
const plannedIds = ref<Set<string>>(new Set());

async function planTonight(recipeId: string) {
  if (!auth.loggedIn.value) return;
  try {
    await $fetch("/api/households/mealplans", {
      method: "POST",
      body: { date: new Date().toISOString().slice(0, 10), entryType: "dinner", recipeId },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    const next = new Set(plannedIds.value);
    next.add(recipeId);
    plannedIds.value = next;
  }
  catch {
    // Non-blocking
  }
}

async function loadStats() {
  if (!auth.loggedIn.value) return;
  try {
    stats.value = await $fetch<TimelineStats>("/api/recipes/timeline/events/stats", {
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
  }
  catch {
    stats.value = null;
  }
}

onMounted(loadStats);
</script>

<style scoped>
.mise-stats-kpis {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 10px;
}

@media (max-width: 760px) {
  .mise-stats-kpis {
    grid-template-columns: repeat(2, 1fr);
  }
}

.mise-stat-card,
.mise-stats-panel {
  padding: 14px 16px;
  border-radius: 10px;
  border: 1px solid var(--mise-border);
  background: var(--mise-surface);
}

.mise-stat-label {
  font-family: var(--mise-mono);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--mise-text-faint);
}

.mise-stat-val {
  font-size: 22px;
  font-weight: 700;
  letter-spacing: -0.02em;
  margin-top: 3px;
}

.mise-stat-val--accent {
  color: var(--mise-accent);
}

.mise-stat-sub {
  font-family: var(--mise-mono);
  font-size: 11px;
  color: var(--mise-text-muted);
  margin-top: 2px;
}

.mise-stats-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 12px;
}

@media (max-width: 780px) {
  .mise-stats-grid {
    grid-template-columns: 1fr;
  }
}

.mise-bar-row {
  margin-bottom: 9px;
}

.mise-bar-row:last-child {
  margin-bottom: 0;
}

.mise-bar-track {
  height: 6px;
  border-radius: 999px;
  background: var(--mise-surface-2);
  overflow: hidden;
}

.mise-bar-fill {
  height: 100%;
  border-radius: 999px;
  background: var(--mise-accent);
}

.mise-ing-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 999px;
  font-size: 12px;
  background: var(--mise-surface-2);
  border: 1px solid var(--mise-border);
}

.mise-hof-row,
.mise-note-row {
  padding: 6px 0;
  border-bottom: 1px solid var(--mise-border);
  font-size: 13px;
}

.mise-hof-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.mise-hof-row:last-child,
.mise-note-row:last-child {
  border-bottom: none;
}

.mise-hof-link {
  color: inherit;
  text-decoration: none;
  font-weight: 600;
}

.mise-hof-link:hover {
  color: var(--mise-accent);
}

.mise-hof-count {
  font-family: var(--mise-mono);
  font-size: 11px;
  color: var(--mise-text-muted);
  white-space: nowrap;
}

.mise-note-text {
  font-size: 12px;
  color: var(--mise-text-muted);
  margin-top: 2px;
}

.mise-overdue-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border-radius: 8px;
  border: 1px solid var(--mise-border);
  background: var(--mise-surface-2);
  font-size: 12.5px;
}
</style>
