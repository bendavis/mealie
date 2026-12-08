<template>
  <section
    v-if="auth.loggedIn.value"
    class="mise-home-wrap"
  >
    <div class="mise-home-strip">
      <span class="mise-page-eyebrow mb-0">{{ todayLabel }}</span>
      <div class="d-flex align-center ga-2 flex-wrap">
        <NuxtLink
          :to="`/g/${groupSlug}/recipes/timeline`"
          class="mise-stat-pill mise-stat-pill--link"
        >
          Cooked: <strong>{{ stats?.mealsCookedYtd ?? 0 }}</strong> ↗
        </NuxtLink>
        <NuxtLink
          to="/household/mealplan/planner"
          class="mise-stat-pill mise-stat-pill--link"
        >
          Want to Try: <strong>{{ wantToTryCount }}</strong> ↗
        </NuxtLink>
        <NuxtLink
          to="/household/pantry"
          class="mise-stat-pill mise-stat-pill--link"
        >
          Low Pantry: <strong>{{ lowPantryCount }}</strong> ↗
        </NuxtLink>
      </div>
    </div>

    <!-- 3-Card Mise Home Bento -->
    <div class="mise-bento-3">
      <!-- Card 1: Tonight's Dinner -->
      <div class="mise-bento-card">
        <div class="mise-card-eyebrow">
          <span class="mise-dot" />
          TONIGHT'S DINNER
        </div>
        <template v-if="tonightMeal?.recipe">
          <div class="mise-tonight-row">
            <div
              v-if="tonightMeal.recipe.id"
              class="mise-tonight-thumb"
            >
              <RecipeCardImage
                :recipe-id="tonightMeal.recipe.id"
                :slug="tonightMeal.recipe.slug"
                :image-version="tonightMeal.recipe.image"
                small
                :height="80"
                :min-height="80"
              />
            </div>
            <div class="min-w-0 flex-1">
              <div class="mise-bento-title">
                {{ tonightMeal.recipe.name }}
              </div>
              <p
                v-if="tonightMeal.recipe.description"
                class="mise-bento-sub"
              >
                {{ tonightMeal.recipe.description }}
              </p>
            </div>
          </div>
          <div class="d-flex align-center ga-2 mt-auto pt-4 flex-wrap">
            <v-btn
              color="primary"
              variant="flat"
              size="small"
              :prepend-icon="$miseIcons.chefHat"
              :to="`/g/${groupSlug}/r/${tonightMeal.recipe.slug}`"
            >
              Open & Cook
            </v-btn>
            <v-btn
              variant="outlined"
              size="small"
              to="/household/mealplan/planner"
            >
              Planner
            </v-btn>
          </div>
        </template>
        <template v-else>
          <div class="mise-bento-title">
            Nothing planned tonight
          </div>
          <p class="mise-bento-sub">
            Pick a dish below or run Smart Fill in the planner to use up leftover ingredients.
          </p>
          <div class="d-flex align-center ga-2 mt-auto pt-4">
            <v-btn
              color="primary"
              variant="flat"
              size="small"
              :prepend-icon="$miseIcons.sparkles"
              to="/household/mealplan/planner"
            >
              Plan Tonight
            </v-btn>
          </div>
        </template>
      </div>

      <!-- Card 2: Multi-List Shopping Switcher -->
      <div class="mise-bento-card">
        <div class="d-flex align-center justify-space-between mb-2">
          <div class="mise-card-eyebrow mb-0">
            SHOPPING LISTS
          </div>
          <NuxtLink
            to="/shopping-lists"
            class="mise-bento-link"
          >
            Flow Map →
          </NuxtLink>
        </div>

        <div
          v-if="shoppingLists.length === 0"
          class="mise-bento-sub"
        >
          No shopping lists yet. Create store lists (HEB, Costco, Butcher) to route ingredients in 1 tap.
        </div>
        <div
          v-else
          class="mise-list-switcher"
        >
          <NuxtLink
            v-for="list in shoppingLists.slice(0, 4)"
            :key="list.id"
            :to="`/shopping-lists/${list.id}`"
            class="mise-list-row"
          >
            <span class="text-truncate font-weight-medium">{{ list.name }}</span>
            <span class="mise-mono mise-faint">Open →</span>
          </NuxtLink>
        </div>
        <div class="mt-auto pt-3">
          <v-btn
            variant="outlined"
            size="small"
            block
            :prepend-icon="$miseIcons.cartOutline"
            to="/shopping-lists"
          >
            All Stores Master View
          </v-btn>
        </div>
      </div>

      <!-- Card 3: Pantry Restock Radar -->
      <div class="mise-bento-card">
        <div class="d-flex align-center justify-space-between mb-2">
          <div class="mise-card-eyebrow mb-0">
            <v-icon
              size="13"
              color="primary"
            >
              {{ $miseIcons.fridgeOutline }}
            </v-icon>
            PANTRY RESTOCK RADAR
          </div>
          <NuxtLink
            to="/household/pantry"
            class="mise-bento-link"
          >
            Pantry →
          </NuxtLink>
        </div>

        <div
          v-if="lowPantryFoods.length === 0"
          class="mise-pantry-ok"
        >
          <div class="mise-bento-title">
            All stocked
          </div>
          <p class="mise-bento-sub">
            {{ totalPantryCount > 0 ? `All ${totalPantryCount} pantry staples are in stock. Mark items Low in Pantry or Cook Mode to see them here.` : "Add everyday staples to your Pantry to track what's running low." }}
          </p>
          <div class="mt-auto pt-3">
            <v-btn
              variant="outlined"
              size="small"
              block
              :prepend-icon="$miseIcons.fridgeOutline"
              to="/household/pantry"
            >
              Manage Pantry
            </v-btn>
          </div>
        </div>

        <template v-else>
          <div class="mise-list-switcher">
            <div
              v-for="food in lowPantryFoods.slice(0, 4)"
              :key="food.id"
              class="mise-pantry-row"
            >
              <span class="text-truncate font-weight-medium">{{ food.name }}</span>
              <v-btn
                size="x-small"
                variant="tonal"
                color="primary"
                :disabled="restockedIds.has(food.id) || !shoppingLists.length"
                @click="restockFood(food)"
              >
                {{ restockedIds.has(food.id) ? "Added ✓" : "+ List" }}
              </v-btn>
            </div>
          </div>
          <div class="mt-auto pt-3">
            <v-btn
              variant="outlined"
              size="small"
              block
              :prepend-icon="$miseIcons.fridgeOutline"
              to="/household/pantry"
            >
              View All Low ({{ lowPantryFoods.length }})
            </v-btn>
          </div>
        </template>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import RecipeCardImage from "~/components/Domain/Recipe/RecipeCardImage.vue";
import { useHouseholdPantry } from "~/composables/use-household-pantry";

const auth = useMealieAuth();
const route = useRoute();
const { pantryFoods } = useHouseholdPantry();

const groupSlug = computed(() => (route.params.groupSlug as string) || auth.user.value?.groupSlug || "home");

const todayLabel = computed(() =>
  new Intl.DateTimeFormat("en-US", { weekday: "long", month: "short", day: "numeric" }).format(new Date()),
);

const tonightMeal = ref<{
  recipe?: { id?: string; name: string; slug: string; image?: string | null; description?: string } | null;
} | null>(null);
const shoppingLists = ref<Array<{ id: string; name: string }>>([]);
const wantToTryCount = ref(0);
const pantryStatuses = ref<Record<string, "in_stock" | "low">>({});
const restockedIds = ref<Set<string>>(new Set());
const stats = ref<{ mealsCookedYtd: number; currentStreakDays: number; estimatedSavedUsd: number } | null>(null);

const totalPantryCount = computed(() => pantryFoods.value.length);
const lowPantryFoods = computed(() =>
  pantryFoods.value.filter(f => pantryStatuses.value[f.id] === "low"),
);
const lowPantryCount = computed(() =>
  Object.values(pantryStatuses.value).filter(s => s === "low").length,
);

async function restockFood(food: { id: string; name: string }) {
  const targetList = shoppingLists.value[0];
  if (!targetList || !auth.loggedIn.value) return;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  try {
    await $fetch("/api/households/shopping/items", {
      method: "POST",
      body: {
        shoppingListId: targetList.id,
        foodId: food.id,
        note: food.name,
        quantity: 1,
      },
      headers,
    });
    const next = new Set(restockedIds.value);
    next.add(food.id);
    restockedIds.value = next;
  }
  catch {
    // Non-blocking
  }
}

async function loadHomeData() {
  if (!auth.loggedIn.value) return;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;

  const [todayRes, listsRes, wttRes, pantryRes, statsRes] = await Promise.allSettled([
    $fetch<Array<{ entryType?: string; recipe?: { id?: string; name: string; slug: string; image?: string | null; description?: string } | null }>>(
      "/api/households/mealplans/today",
      { headers },
    ),
    $fetch<{ items: Array<{ id: string; name: string }> }>("/api/households/shopping/lists", {
      params: { perPage: 10 },
      headers,
    }),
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
  if (listsRes.status === "fulfilled" && Array.isArray(listsRes.value?.items)) {
    shoppingLists.value = listsRes.value.items;
  }
  if (wttRes.status === "fulfilled" && Array.isArray(wttRes.value)) {
    wantToTryCount.value = wttRes.value.length;
  }
  if (pantryRes.status === "fulfilled" && pantryRes.value?.statuses) {
    pantryStatuses.value = pantryRes.value.statuses;
  }
  if (statsRes.status === "fulfilled" && statsRes.value) {
    stats.value = statsRes.value;
  }
}

onMounted(loadHomeData);
</script>

<style scoped>
.mise-home-wrap {
  max-width: 1280px;
  margin: 0 auto;
  padding: 12px 24px 12px;
}

.mise-home-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}

@media (max-width: 780px) {
  .mise-home-wrap {
    padding: 10px 16px 10px;
  }
}

.mise-stat-pill {
  font-family: var(--mise-mono);
  font-size: 11.5px;
  padding: 4px 10px;
  border-radius: 999px;
  border: 1px solid var(--mise-border);
  background: var(--mise-surface);
  color: var(--mise-text-muted);
  text-decoration: none;
}

.mise-stat-pill--link:hover {
  border-color: var(--mise-border-strong);
  color: var(--mise-text);
}

.mise-bento-3 {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 14px;
}

@media (max-width: 960px) {
  .mise-bento-3 {
    grid-template-columns: 1fr;
  }
}

.mise-bento-card {
  padding: 18px 20px;
  border-radius: var(--mise-radius, 10px);
  border: 1px solid var(--mise-border);
  background: var(--mise-surface);
  display: flex;
  flex-direction: column;
  min-height: 170px;
}

.mise-card-eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-family: var(--mise-mono);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--mise-accent);
  margin-bottom: 8px;
}

.mise-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--mise-accent);
}

.mise-bento-title {
  font-size: 18px;
  font-weight: 700;
  letter-spacing: -0.02em;
  line-height: 1.25;
}

.mise-bento-sub {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--mise-text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.mise-bento-link {
  font-family: var(--mise-mono);
  font-size: 11px;
  font-weight: 600;
  color: var(--mise-accent);
  text-decoration: none;
}

.mise-list-switcher {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.mise-list-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 8px;
  border-radius: 6px;
  text-decoration: none;
  color: var(--mise-text);
  font-size: 13px;
  background: var(--mise-surface-2);
}

.mise-list-row:hover {
  background: var(--mise-surface-hover);
}

.mise-faint {
  font-size: 11px;
  color: var(--mise-text-faint);
}

.mise-tonight-row {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.mise-tonight-thumb {
  width: 80px;
  height: 80px;
  border-radius: 8px;
  overflow: hidden;
  flex-shrink: 0;
  border: 1px solid var(--mise-border);
}

.mise-pantry-ok {
  display: flex;
  flex-direction: column;
  flex: 1;
}

.mise-pantry-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 10px;
  border-radius: 6px;
  font-size: 13px;
  background: var(--mise-surface-2);
}
</style>
