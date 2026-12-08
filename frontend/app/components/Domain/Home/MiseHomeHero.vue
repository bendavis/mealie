<template>
  <section
    v-if="auth.isLoggedIn.value"
    class="mise-home-wrap"
  >
    <div class="mise-page-head">
      <div>
        <div class="mise-page-eyebrow">
          {{ todayLabel }}
        </div>
        <h1 class="mise-page-title">
          {{ greeting }}, {{ firstName }}
        </h1>
      </div>
      <div class="d-flex align-center ga-2 flex-wrap">
        <v-btn
          variant="outlined"
          size="small"
          prepend-icon="mdi-calendar-outline"
          to="/household/mealplan/planner"
        >
          Meal Plan
        </v-btn>
        <v-btn
          variant="outlined"
          size="small"
          prepend-icon="mdi-cart-outline"
          to="/shopping-lists"
        >
          Shopping Lists
        </v-btn>
        <v-btn
          variant="outlined"
          size="small"
          prepend-icon="mdi-fridge-outline"
          to="/household/pantry"
        >
          Pantry
        </v-btn>
      </div>
    </div>

    <div class="mise-home-grid">
      <!-- Tonight's Dinner Hero Card -->
      <div class="mise-tonight-card">
        <div class="mise-tonight-eyebrow">
          <span class="mise-tonight-dot" />
          TONIGHT'S DINNER
        </div>
        <template v-if="tonightMeal?.recipe">
          <div class="mise-tonight-title">
            {{ tonightMeal.recipe.name }}
          </div>
          <p
            v-if="tonightMeal.recipe.description"
            class="mise-tonight-desc"
          >
            {{ tonightMeal.recipe.description }}
          </p>
          <div class="d-flex align-center ga-2 mt-4 flex-wrap">
            <v-btn
              color="primary"
              variant="flat"
              size="small"
              prepend-icon="mdi-chef-hat"
              :to="`/g/${groupSlug}/r/${tonightMeal.recipe.slug}`"
            >
              Open & Cook
            </v-btn>
            <v-btn
              variant="outlined"
              size="small"
              to="/household/mealplan/planner"
            >
              View Week
            </v-btn>
          </div>
        </template>
        <template v-else>
          <div class="mise-tonight-title">
            Nothing planned for tonight yet
          </div>
          <p class="mise-tonight-desc">
            Pick a recipe below or use Smart Fill in the Meal Planner to plan your week around leftover ingredients.
          </p>
          <div class="d-flex align-center ga-2 mt-4 flex-wrap">
            <v-btn
              color="primary"
              variant="flat"
              size="small"
              prepend-icon="mdi-sparkles"
              to="/household/mealplan/planner"
            >
              Plan Tonight
            </v-btn>
          </div>
        </template>
      </div>

      <!-- 4-KPI Swiss Strip -->
      <div class="mise-kpi-quad">
        <NuxtLink
          to="/household/mealplan/planner"
          class="mise-kpi-tile"
        >
          <div class="mise-kpi-tile__label">
            COOKED YTD
          </div>
          <div class="mise-kpi-tile__val">
            {{ stats?.mealsCookedYtd ?? 0 }}
          </div>
          <div class="mise-kpi-tile__sub">
            {{ stats?.currentStreakDays ?? 0 }}d streak
          </div>
        </NuxtLink>

        <NuxtLink
          :to="`/g/${groupSlug}/recipes/timeline`"
          class="mise-kpi-tile"
        >
          <div class="mise-kpi-tile__label">
            EST. SAVED
          </div>
          <div class="mise-kpi-tile__val mise-kpi-tile__val--accent">
            ${{ Math.round(stats?.estimatedSavedUsd ?? 0) }}
          </div>
          <div class="mise-kpi-tile__sub">
            vs takeout
          </div>
        </NuxtLink>

        <div class="mise-kpi-tile">
          <div class="mise-kpi-tile__label">
            WANT TO TRY
          </div>
          <div class="mise-kpi-tile__val">
            {{ wantToTryCount }}
          </div>
          <div class="mise-kpi-tile__sub">
            queued recipes
          </div>
        </div>

        <NuxtLink
          to="/household/pantry"
          class="mise-kpi-tile"
        >
          <div class="mise-kpi-tile__label">
            RUNNING LOW
          </div>
          <div class="mise-kpi-tile__val">
            {{ lowPantryCount }}
          </div>
          <div class="mise-kpi-tile__sub">
            pantry items
          </div>
        </NuxtLink>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
const auth = useMealieAuth();
const route = useRoute();

const groupSlug = computed(() => (route.params.groupSlug as string) || auth.user.value?.groupSlug || "home");
const firstName = computed(() => auth.user.value?.fullName?.split(" ")[0] || "Chef");

const greeting = computed(() => {
  const hr = new Date().getHours();
  if (hr < 12) return "Good morning";
  if (hr < 17) return "Good afternoon";
  return "Good evening";
});

const todayLabel = computed(() =>
  new Intl.DateTimeFormat("en-US", { weekday: "long", month: "short", day: "numeric" }).format(new Date()),
);

const tonightMeal = ref<{ recipe?: { name: string; slug: string; description?: string } | null } | null>(null);
const wantToTryCount = ref(0);
const lowPantryCount = ref(0);
const stats = ref<{ mealsCookedYtd: number; currentStreakDays: number; estimatedSavedUsd: number } | null>(null);

async function loadHomeData() {
  if (!auth.isLoggedIn.value) return;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;

  const [todayRes, wttRes, pantryRes, statsRes] = await Promise.allSettled([
    $fetch<Array<{ entryType?: string; recipe?: { name: string; slug: string; description?: string } | null }>>(
      "/api/households/mealplans/today",
      { headers },
    ),
    $fetch<Array<{ recipeId: string }>>("/api/households/self/want-to-try", { headers }),
    $fetch<{ statuses: Record<string, "in_stock" | "low"> }>("/api/households/pantry/statuses", { headers }),
    $fetch<{ mealsCookedYtd: number; currentStreakDays: number; estimatedSavedUsd: number }>(
      "/api/recipes/timeline/events/stats",
      { headers },
    ),
  ]);

  if (todayRes.status === "fulfilled" && Array.isArray(todayRes.value)) {
    tonightMeal.value = todayRes.value.find(m => m.entryType === "dinner" && m.recipe)
      || todayRes.value.find(m => m.recipe)
      || null;
  }
  if (wttRes.status === "fulfilled" && Array.isArray(wttRes.value)) {
    wantToTryCount.value = wttRes.value.length;
  }
  if (pantryRes.status === "fulfilled" && pantryRes.value?.statuses) {
    lowPantryCount.value = Object.values(pantryRes.value.statuses).filter(s => s === "low").length;
  }
  if (statsRes.status === "fulfilled" && statsRes.value) {
    stats.value = statsRes.value;
  }
}

onMounted(loadHomeData);
</script>

<style scoped>
.mise-home-wrap {
  max-width: 1320px;
  margin: 0 auto;
  padding: 20px 24px 8px;
}

@media (max-width: 780px) {
  .mise-home-wrap {
    padding: 14px 16px 4px;
  }
}

.mise-home-grid {
  display: grid;
  grid-template-columns: 1.35fr 1fr;
  gap: 14px;
}

@media (max-width: 900px) {
  .mise-home-grid {
    grid-template-columns: 1fr;
  }
}

.mise-tonight-card {
  padding: 20px 22px;
  border-radius: var(--mise-radius, 10px);
  border: 1px solid var(--mise-border);
  background: var(--mise-surface);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
}

.mise-tonight-eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-family: var(--mise-mono);
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: var(--mise-accent);
  margin-bottom: 8px;
}

.mise-tonight-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--mise-accent);
}

.mise-tonight-title {
  font-size: 20px;
  font-weight: 700;
  letter-spacing: -0.02em;
  line-height: 1.25;
  color: var(--mise-text);
}

.mise-tonight-desc {
  margin: 6px 0 0;
  font-size: 13.5px;
  color: var(--mise-text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.mise-kpi-quad {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
}

.mise-kpi-tile {
  padding: 14px 16px;
  border-radius: var(--mise-radius, 10px);
  border: 1px solid var(--mise-border);
  background: var(--mise-surface);
  text-decoration: none;
  color: inherit;
  transition: border-color 120ms ease;
}

.mise-kpi-tile:hover {
  border-color: var(--mise-border-strong);
}

.mise-kpi-tile__label {
  font-family: var(--mise-mono);
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.06em;
  color: var(--mise-text-faint);
}

.mise-kpi-tile__val {
  font-size: 24px;
  font-weight: 700;
  letter-spacing: -0.02em;
  margin-top: 4px;
  color: var(--mise-text);
}

.mise-kpi-tile__val--accent {
  color: var(--mise-accent);
}

.mise-kpi-tile__sub {
  font-family: var(--mise-mono);
  font-size: 11px;
  color: var(--mise-text-muted);
  margin-top: 2px;
}
</style>
