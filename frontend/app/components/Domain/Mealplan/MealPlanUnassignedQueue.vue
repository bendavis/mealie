<template>
  <v-card
    v-if="queuedRecipes.length > 0"
    variant="flat"
    border
    class="mise-queue-sidebar mt-3"
  >
    <div class="mise-queue-head">
      <span class="mise-queue-eyebrow">UNASSIGNED ({{ queuedRecipes.length }})</span>
      <span class="mise-queue-hint">Drag onto calendar</span>
    </div>

    <div class="mise-queue-items">
      <div
        v-for="item in queuedRecipes"
        :key="item.recipeId"
        class="mise-queue-row"
        draggable="true"
        @dragstart="onDragStart($event, item)"
      >
        <div class="mise-queue-thumb">
          <RecipeCardImage
            :recipe-id="item.recipeId"
            :slug="item.slug"
            :image-version="item.image"
            tiny
            :height="32"
            :min-height="32"
          />
        </div>
        <NuxtLink
          :to="`/g/${groupSlug}/r/${item.slug}`"
          class="mise-queue-name text-truncate"
          :title="item.name"
          draggable="false"
        >
          {{ item.name }}
        </NuxtLink>
        <button
          type="button"
          class="mise-queue-remove"
          aria-label="Remove from queue"
          title="Remove"
          @click="removeFromQueue(item)"
        >
          ×
        </button>
      </div>
    </div>
  </v-card>
</template>

<script setup lang="ts">
import RecipeCardImage from "~/components/Domain/Recipe/RecipeCardImage.vue";

export interface QueuedMealItem {
  recipeId: string;
  slug: string;
  name: string;
  image?: unknown;
}

const auth = useMealieAuth();
const groupSlug = computed(() => auth.user.value?.groupSlug || "home");
const queuedRecipes = ref<QueuedMealItem[]>([]);

function onDragStart(e: DragEvent, item: QueuedMealItem) {
  if (!e.dataTransfer) return;
  e.dataTransfer.effectAllowed = "move";
  e.dataTransfer.setData("application/x-mise-queue-recipe", JSON.stringify(item));
}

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
    const res = await $fetch<{ items: Array<{ id: string; slug: string; name: string; image?: unknown }> }>("/api/recipes", {
      params: { perPage: 250 },
      headers,
    });
    const byId = new Map((res.items || []).map(r => [r.id, r]));
    queuedRecipes.value = raw
      .map((item) => {
        const rec = byId.get(item.recipeId);
        return rec ? { recipeId: rec.id, slug: rec.slug, name: rec.name, image: rec.image } : null;
      })
      .filter((x): x is QueuedMealItem => Boolean(x && idSet.has(x.recipeId)));
  }
  catch {
    queuedRecipes.value = [];
  }
}

async function removeFromQueue(item: QueuedMealItem) {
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

function onQueueChanged(e: Event) {
  const detail = (e as CustomEvent<{ recipeId?: string }>).detail;
  if (detail?.recipeId) {
    queuedRecipes.value = queuedRecipes.value.filter(q => q.recipeId !== detail.recipeId);
  }
  else {
    loadQueue();
  }
}

onMounted(() => {
  loadQueue();
  window.addEventListener("mise:queue-updated", onQueueChanged);
});

onUnmounted(() => {
  window.removeEventListener("mise:queue-updated", onQueueChanged);
});
</script>

<style scoped>
.mise-queue-sidebar {
  overflow: hidden;
}

.mise-queue-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  padding: 8px 10px;
  background: var(--mise-surface-2);
  border-bottom: 1px solid var(--mise-border);
}

.mise-queue-eyebrow {
  font-family: var(--mise-mono);
  font-size: 10px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--mise-accent);
}

.mise-queue-hint {
  font-size: 10.5px;
  color: var(--mise-text-faint);
}

.mise-queue-items {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px;
  max-height: 360px;
  overflow-y: auto;
}

.mise-queue-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 5px 6px;
  border-radius: 7px;
  border: 1px solid var(--mise-border);
  background: var(--mise-bg);
  cursor: grab;
  transition: border-color 120ms ease;
}

.mise-queue-row:hover {
  border-color: var(--mise-accent);
}

.mise-queue-row:active {
  cursor: grabbing;
}

.mise-queue-thumb {
  width: 32px;
  height: 32px;
  border-radius: 5px;
  overflow: hidden;
  flex-shrink: 0;
  pointer-events: none;
}

.mise-queue-name {
  flex: 1;
  min-width: 0;
  font-size: 12.5px;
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
  font-size: 15px;
  line-height: 1;
  cursor: pointer;
  padding: 2px 4px;
  flex-shrink: 0;
}

.mise-queue-remove:hover {
  color: var(--mise-accent);
}
</style>
