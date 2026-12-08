<template>
  <div
    v-if="stats"
    class="mise-timeline-stats mb-6"
  >
    <!-- KPI Strip -->
    <div class="mise-stats-kpis">
      <div class="mise-stat-card">
        <div class="mise-stat-label">
          COOKED YTD
        </div>
        <div class="mise-stat-val">
          {{ stats.mealsCookedYtd }}
        </div>
      </div>
      <div class="mise-stat-card">
        <div class="mise-stat-label">
          CURRENT STREAK
        </div>
        <div class="mise-stat-val">
          {{ stats.currentStreakDays }}d
        </div>
      </div>
      <div class="mise-stat-card">
        <div class="mise-stat-label">
          BEST STREAK
        </div>
        <div class="mise-stat-val">
          {{ stats.bestStreakDays }}d
        </div>
      </div>
      <div class="mise-stat-card">
        <div class="mise-stat-label">
          EST. SAVED VS TAKEOUT
        </div>
        <div class="mise-stat-val mise-stat-val--accent">
          ${{ Math.round(stats.estimatedSavedUsd) }}
        </div>
      </div>
    </div>

    <!-- 16-Week Activity Heatmap + Hall of Fame -->
    <div class="mise-stats-lower mt-4">
      <div class="mise-stats-panel">
        <div class="mise-stat-label mb-2">
          16-WEEK COOKING ACTIVITY
        </div>
        <div class="mise-heatmap">
          <div
            v-for="cell in heatmapCells"
            :key="cell.date"
            class="mise-heat-cell"
            :class="`mise-heat-cell--l${cell.level}`"
            :title="`${cell.date}: ${cell.count} cooked`"
          />
        </div>
      </div>

      <div class="mise-stats-panel">
        <div class="mise-stat-label mb-2">
          HALL OF FAME
        </div>
        <div
          v-if="stats.topRecipes.length === 0"
          class="text-caption text-medium-emphasis"
        >
          Cook a few recipes to build your Hall of Fame.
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
    </div>

    <!-- Dust Off Tonight? Overdue High-Rated Recipes -->
    <div
      v-if="stats.overdueRecipes.length"
      class="mise-stats-panel mt-3"
    >
      <div class="mise-stat-label mb-2">
        DUST OFF TONIGHT? (HAVEN'T MADE RECENTLY)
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
          <span class="mise-hof-count">{{ ov.daysSinceLastMade }}d ago</span>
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
  currentStreakDays: number;
  bestStreakDays: number;
  mealsCookedYtd: number;
  estimatedSavedUsd: number;
  heatmap: Record<string, number>;
  topRecipes: Array<{ recipeId: string; slug: string; name: string; cookCount: number }>;
  overdueRecipes: Array<{ recipeId: string; slug: string; name: string; daysSinceLastMade: number }>;
}

const auth = useMealieAuth();
const route = useRoute();
const groupSlug = computed(() => (route.params.groupSlug as string) || auth.user.value?.groupSlug || "home");
const stats = ref<TimelineStats | null>(null);
const plannedIds = ref<Set<string>>(new Set());

async function planTonight(recipeId: string) {
  if (!auth.isLoggedIn.value) return;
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

const heatmapCells = computed(() => {
  const cells: Array<{ date: string; count: number; level: number }> = [];
  const map = stats.value?.heatmap || {};
  const today = new Date();
  for (let i = 111; i >= 0; i--) {
    const d = new Date(today);
    d.setDate(today.getDate() - i);
    const iso = d.toISOString().slice(0, 10);
    const count = map[iso] || 0;
    const level = count === 0 ? 0 : count === 1 ? 1 : count === 2 ? 2 : 3;
    cells.push({ date: iso, count, level });
  }
  return cells;
});

async function loadStats() {
  if (!auth.isLoggedIn.value) return;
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

@media (max-width: 720px) {
  .mise-stats-kpis {
    grid-template-columns: repeat(2, 1fr);
  }
}

.mise-stat-card,
.mise-stats-panel {
  padding: 14px 16px;
  border-radius: 10px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  background: var(--mise-surface, #ffffff);
}

.mise-stat-label {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.05em;
  color: var(--mise-text-muted, #64748b);
}

.mise-stat-val {
  font-size: 24px;
  font-weight: 700;
  margin-top: 4px;
}

.mise-stat-val--accent {
  color: var(--mise-accent, #e85d04);
}

.mise-stats-lower {
  display: grid;
  grid-template-columns: 1.5fr 1fr;
  gap: 12px;
}

@media (max-width: 780px) {
  .mise-stats-lower {
    grid-template-columns: 1fr;
  }
}

.mise-heatmap {
  display: grid;
  grid-template-columns: repeat(16, 1fr);
  gap: 4px;
}

.mise-heat-cell {
  aspect-ratio: 1;
  border-radius: 3px;
  background: var(--mise-surface-2, #e2e8f0);
}

.mise-heat-cell--l1 {
  background: rgba(232, 93, 4, 0.3);
}

.mise-heat-cell--l2 {
  background: rgba(232, 93, 4, 0.62);
}

.mise-heat-cell--l3 {
  background: var(--mise-accent, #e85d04);
}

.mise-hof-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 0;
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.06));
  font-size: 13px;
}

.mise-hof-row:last-child {
  border-bottom: none;
}

.mise-hof-link {
  color: inherit;
  text-decoration: none;
  font-weight: 600;
}

.mise-hof-link:hover {
  color: var(--mise-accent, #e85d04);
}

.mise-hof-count {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  color: var(--mise-text-muted, #64748b);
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
