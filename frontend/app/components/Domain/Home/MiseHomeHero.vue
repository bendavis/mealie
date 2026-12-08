<template>
  <section
    v-if="auth.loggedIn.value"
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
        <span class="mise-stat-pill">Cooked YTD: <strong>{{ stats?.mealsCookedYtd ?? 0 }}</strong></span>
        <span class="mise-stat-pill">Streak: <strong>{{ stats?.currentStreakDays ?? 0 }}d</strong></span>
        <span class="mise-stat-pill">Want to Try: <strong>{{ wantToTryCount }}</strong></span>
        <NuxtLink
          to="/household/pantry"
          class="mise-stat-pill mise-stat-pill--link"
        >
          Low Pantry: <strong>{{ lowPantryCount }}</strong>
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
          <div class="mise-bento-title">
            {{ tonightMeal.recipe.name }}
          </div>
          <p
            v-if="tonightMeal.recipe.description"
            class="mise-bento-sub"
          >
            {{ tonightMeal.recipe.description }}
          </p>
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

      <!-- Card 3: AI Copilot Quick-Ask -->
      <div class="mise-bento-card">
        <div class="mise-card-eyebrow">
          <v-icon
            size="13"
            color="primary"
          >
            {{ $miseIcons.sparkles }}
          </v-icon>
          KITCHEN ASSISTANT
        </div>
        <form
          class="mise-quick-ai-form"
          @submit.prevent="askQuickAi(quickPrompt)"
        >
          <input
            v-model="quickPrompt"
            type="text"
            class="mise-quick-ai-input"
            placeholder="What can I cook with what's in my pantry?"
            :disabled="aiLoading"
          >
          <v-btn
            color="primary"
            variant="flat"
            size="small"
            type="submit"
            :loading="aiLoading"
            :disabled="!quickPrompt.trim()"
          >
            Ask
          </v-btn>
        </form>
        <div
          v-if="aiReply"
          class="mise-quick-ai-reply mt-3"
        >
          {{ aiReply }}
        </div>
        <div
          v-else
          class="d-flex flex-wrap ga-1 mt-3"
        >
          <button
            v-for="chip in ['What can I cook tonight?', 'Low pantry items', 'Smart fill my week']"
            :key="chip"
            type="button"
            class="mise-quick-chip"
            @click="askQuickAi(chip)"
          >
            {{ chip }}
          </button>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { useMiseAiApi } from "~/lib/api/user/mise-ai";

const auth = useMealieAuth();
const route = useRoute();
const aiApi = useMiseAiApi();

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
const shoppingLists = ref<Array<{ id: string; name: string }>>([]);
const wantToTryCount = ref(0);
const lowPantryCount = ref(0);
const stats = ref<{ mealsCookedYtd: number; currentStreakDays: number; estimatedSavedUsd: number } | null>(null);

const quickPrompt = ref("");
const aiLoading = ref(false);
const aiReply = ref("");

async function askQuickAi(text: string) {
  const clean = text.trim();
  if (!clean || aiLoading.value) return;
  quickPrompt.value = clean;
  aiLoading.value = true;
  try {
    const res = await aiApi.chat(clean, { routeName: "home" });
    aiReply.value = res.reply;
  }
  catch {
    aiReply.value = "Could not reach Kitchen Assistant.";
  }
  finally {
    aiLoading.value = false;
  }
}

async function loadHomeData() {
  if (!auth.loggedIn.value) return;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;

  const [todayRes, listsRes, wttRes, pantryRes, statsRes] = await Promise.allSettled([
    $fetch<Array<{ entryType?: string; recipe?: { name: string; slug: string; description?: string } | null }>>(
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
  max-width: 1280px;
  margin: 0 auto;
  padding: 20px 24px 16px;
}

@media (max-width: 780px) {
  .mise-home-wrap {
    padding: 14px 16px 12px;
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

.mise-quick-ai-form {
  display: flex;
  gap: 6px;
}

.mise-quick-ai-input {
  flex: 1;
  min-width: 0;
  padding: 7px 10px;
  border-radius: 7px;
  border: 1px solid var(--mise-border-strong);
  background: var(--mise-bg);
  font-size: 13px;
  color: var(--mise-text);
  outline: none;
}

.mise-quick-ai-input:focus {
  border-color: var(--mise-accent);
}

.mise-quick-chip {
  padding: 3px 9px;
  border-radius: 999px;
  font-size: 11.5px;
  border: 1px dashed var(--mise-border-strong);
  background: transparent;
  color: var(--mise-text-muted);
  cursor: pointer;
}

.mise-quick-chip:hover {
  border-style: solid;
  color: var(--mise-text);
}

.mise-quick-ai-reply {
  padding: 9px 11px;
  border-radius: 8px;
  background: var(--mise-surface-2);
  font-size: 12.5px;
  line-height: 1.45;
  max-height: 92px;
  overflow-y: auto;
}
</style>
