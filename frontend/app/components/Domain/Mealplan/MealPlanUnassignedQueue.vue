<template>
  <section
    v-if="queuedRecipes.length > 0"
    class="mise-queue-bar mb-3"
  >
    <div class="mise-queue-head">
      <div class="d-flex align-center ga-2">
        <span class="mise-queue-eyebrow">UNASSIGNED MEAL QUEUE ({{ queuedRecipes.length }})</span>
        <span class="mise-queue-hint d-none d-sm-inline">Pick a day to place on your calendar</span>
      </div>
      <button
        type="button"
        class="mise-queue-toggle"
        @click="collapsed = !collapsed"
      >
        {{ collapsed ? "Show" : "Hide" }}
      </button>
    </div>

    <div
      v-if="!collapsed"
      class="mise-queue-list"
    >
      <div
        v-for="item in queuedRecipes"
        :key="item.recipeId"
        class="mise-queue-card"
      >
        <div class="d-flex align-center justify-space-between ga-2 mb-2">
          <div class="d-flex align-center ga-2 min-w-0">
            <div class="mise-queue-thumb">
              <RecipeCardImage
                :recipe-id="item.recipeId"
                :slug="item.slug"
                :image-version="item.image"
                tiny
                :height="34"
                :min-height="34"
              />
            </div>
            <NuxtLink
              :to="`/g/${groupSlug}/r/${item.slug}`"
              class="mise-queue-name text-truncate"
            >
              {{ item.name }}
            </NuxtLink>
          </div>
          <button
            type="button"
            class="mise-queue-remove"
            aria-label="Remove from queue"
            @click="removeFromQueue(item)"
          >
            ×
          </button>
        </div>

        <!-- 1-Tap Day Assignment Pills -->
        <div class="mise-day-pills">
          <button
            v-for="day in upcomingDays"
            :key="day.iso"
            type="button"
            class="mise-day-pill"
            :disabled="assigningId === item.recipeId"
            @click="assignToDate(item, day.iso)"
          >
            {{ day.label }}
          </button>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import RecipeCardImage from "~/components/Domain/Recipe/RecipeCardImage.vue";

interface QueuedRecipe {
  recipeId: string;
  slug: string;
  name: string;
  image?: unknown;
}

const emit = defineEmits<{
  assigned: [];
}>();

const auth = useMealieAuth();
const groupSlug = computed(() => auth.user.value?.groupSlug || "home");

const collapsed = ref(false);
const assigningId = ref<string | null>(null);
const queuedRecipes = ref<QueuedRecipe[]>([]);

const upcomingDays = computed(() => {
  const days: Array<{ iso: string; label: string }> = [];
  const base = new Date();
  for (let i = 0; i < 7; i++) {
    const d = new Date(base);
    d.setDate(base.getDate() + i);
    const iso = d.toISOString().slice(0, 10);
    const label = i === 0
      ? "Today"
      : i === 1
        ? "Tmrw"
        : new Intl.DateTimeFormat("en-US", { weekday: "short" }).format(d);
    days.push({ iso, label });
  }
  return days;
});

async function loadQueue() {
  if (!auth.loggedIn.value) return;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  try {
    const raw = await $fetch<Array<{ recipeId: string }>>("/api/households/self/want-to-try", { headers });
    if (!raw?.length) {
      queuedRecipes.value = [];
      return;
    }
    const idSet = new Set(raw.map(r => r.recipeId));
    // Resolve recipe names/slugs from library
    const res = await $fetch<{ items: Array<{ id: string; slug: string; name: string; image?: unknown }> }>("/api/recipes", {
      params: { perPage: 200 },
      headers,
    });
    const byId = new Map((res.items || []).map(r => [r.id, r]));
    queuedRecipes.value = raw
      .map((item) => {
        const rec = byId.get(item.recipeId);
        return rec ? { recipeId: rec.id, slug: rec.slug, name: rec.name, image: rec.image } : null;
      })
      .filter((x): x is QueuedRecipe => Boolean(x && idSet.has(x.recipeId)));
  }
  catch {
    queuedRecipes.value = [];
  }
}

async function assignToDate(item: QueuedRecipe, dateIso: string) {
  assigningId.value = item.recipeId;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  try {
    await $fetch("/api/households/mealplans", {
      method: "POST",
      body: { date: dateIso, entryType: "dinner", recipeId: item.recipeId },
      headers,
    });
    // Graduate out of unassigned queue once placed on the calendar
    await $fetch(`/api/households/self/recipes/${item.slug}/want-to-try`, {
      method: "DELETE",
      headers,
    });
    queuedRecipes.value = queuedRecipes.value.filter(q => q.recipeId !== item.recipeId);
    emit("assigned");
  }
  finally {
    assigningId.value = null;
  }
}

async function removeFromQueue(item: QueuedRecipe) {
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  queuedRecipes.value = queuedRecipes.value.filter(q => q.recipeId !== item.recipeId);
  try {
    await $fetch(`/api/households/self/recipes/${item.slug}/want-to-try`, {
      method: "DELETE",
      headers,
    });
  }
  catch {
    // Non-blocking
  }
}

onMounted(loadQueue);
</script>

<style scoped>
.mise-queue-bar {
  border: 1px solid var(--mise-border);
  border-radius: 10px;
  background: var(--mise-surface);
  overflow: hidden;
}

.mise-queue-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 14px;
  background: var(--mise-surface-2);
  border-bottom: 1px solid var(--mise-border);
}

.mise-queue-eyebrow {
  font-family: var(--mise-mono);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--mise-accent);
}

.mise-queue-hint {
  font-size: 12px;
  color: var(--mise-text-muted);
}

.mise-queue-toggle {
  font-family: var(--mise-mono);
  font-size: 11px;
  color: var(--mise-text-muted);
  border: none;
  background: transparent;
  cursor: pointer;
}

.mise-queue-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 10px;
  padding: 12px 14px;
}

.mise-queue-card {
  padding: 10px 12px;
  border-radius: 8px;
  border: 1px solid var(--mise-border);
  background: var(--mise-bg);
}

.mise-queue-thumb {
  width: 34px;
  height: 34px;
  border-radius: 6px;
  overflow: hidden;
  flex-shrink: 0;
}

.mise-queue-name {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--mise-text);
  text-decoration: none;
}

.mise-queue-name:hover {
  color: var(--mise-accent);
}

.mise-queue-remove {
  border: none;
  background: transparent;
  color: var(--mise-text-faint);
  font-size: 16px;
  line-height: 1;
  cursor: pointer;
  padding: 0 4px;
}

.mise-queue-remove:hover {
  color: var(--mise-accent);
}

.mise-day-pills {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.mise-day-pill {
  padding: 2px 7px;
  border-radius: 6px;
  font-family: var(--mise-mono);
  font-size: 11px;
  font-weight: 600;
  border: 1px solid var(--mise-border-strong);
  background: var(--mise-surface);
  color: var(--mise-text-muted);
  cursor: pointer;
}

.mise-day-pill:hover {
  border-color: var(--mise-accent);
  background: var(--mise-primary-soft);
  color: var(--mise-accent);
}
</style>
