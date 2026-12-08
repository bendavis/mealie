<template>
  <div class="mise-recipe-toolbar">
    <!-- Smart People-Based Scaling -->
    <div class="mise-people-scaler">
      <span class="mise-people-label">SERVES</span>
      <button
        type="button"
        class="mise-step-btn"
        aria-label="Decrease servings"
        @click="setPeople(Math.max(1, targetPeople - 1))"
      >
        −
      </button>
      <div class="mise-people-pills">
        <button
          v-for="p in PEOPLE_PRESETS"
          :key="p"
          type="button"
          class="mise-people-pill"
          :class="{ 'mise-people-pill--active': targetPeople === p }"
          @click="setPeople(p)"
        >
          {{ p }}
        </button>
      </div>
      <button
        type="button"
        class="mise-step-btn"
        aria-label="Increase servings"
        @click="setPeople(targetPeople + 1)"
      >
        +
      </button>
      <span
        v-if="!PEOPLE_PRESETS.includes(targetPeople as any)"
        class="mise-people-custom"
      >
        {{ targetPeople }}
      </span>
    </div>

    <!-- Primary Mise Recipe Actions -->
    <div class="mise-recipe-actions">
      <v-btn
        color="primary"
        variant="flat"
        size="small"
        :prepend-icon="$miseIcons.chefHat"
        @click="$emit('start-cooking')"
      >
        Start Cooking
      </v-btn>
      <v-btn
        :variant="wantToTry ? 'tonal' : 'outlined'"
        :color="wantToTry ? 'primary' : undefined"
        size="small"
        :prepend-icon="wantToTry ? $miseIcons.bookmark : $miseIcons.bookmarkOutline"
        @click="toggleWantToTry"
      >
        Want to Try
      </v-btn>
      <v-btn
        variant="outlined"
        size="small"
        :prepend-icon="$miseIcons.sparkles"
        @click="$emit('open-ai-studio')"
      >
        Edit with AI
      </v-btn>
    </div>

    <div
      v-if="batchTip"
      class="mise-batch-tip"
    >
      <v-icon
        size="14"
        color="primary"
      >
        {{ $miseIcons.infoOutline }}
      </v-icon>
      <span>{{ batchTip }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { PEOPLE_PRESETS } from "~/composables/use-smart-scaling";
import type { Recipe } from "~/lib/api/types/recipe";

interface Props {
  recipe: Recipe;
  scale: number;
}

const props = defineProps<Props>();

const emit = defineEmits<{
  "update:scale": [val: number];
  "start-cooking": [];
  "open-ai-studio": [];
}>();

const auth = useMealieAuth();
const wantToTry = ref(false);

const baseServings = computed(() => {
  const raw = props.recipe.recipeServings;
  return raw && raw > 0 ? Math.round(raw) : 4;
});

const targetPeople = computed(() => Math.max(1, Math.round(baseServings.value * (props.scale || 1))));

const batchTip = computed(() => {
  if (targetPeople.value >= 8) {
    return `Scaling for ${targetPeople.value} people — split across 2 pans/skillets for even browning; seasonings scale non-linearly so taste before final salting.`;
  }
  if (targetPeople.value === 1) {
    return "Cooking for 1 — watch pan times closely as smaller portions cook ~15% faster.";
  }
  return "";
});

function setPeople(count: number) {
  const safeCount = Math.max(1, count);
  emit("update:scale", Number((safeCount / baseServings.value).toFixed(3)));
}

async function toggleWantToTry() {
  if (!props.recipe.slug || !auth.loggedIn.value) return;
  const next = !wantToTry.value;
  wantToTry.value = next;
  try {
    await $fetch(`/api/households/self/recipes/${props.recipe.slug}/want-to-try`, {
      method: next ? "PUT" : "DELETE",
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
  }
  catch {
    wantToTry.value = !next;
  }
}
</script>

<style scoped>
.mise-recipe-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 10px 14px;
  margin-bottom: 14px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  border-radius: 10px;
  background: var(--mise-surface-2, #f8fafc);
}

.mise-people-scaler {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.mise-people-label {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  font-weight: 600;
  color: var(--mise-text-muted, #64748b);
  margin-right: 4px;
}

.mise-people-pills {
  display: inline-flex;
  padding: 2px;
  border-radius: 8px;
  background: var(--mise-surface, #ffffff);
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
}

.mise-people-pill {
  min-width: 28px;
  height: 26px;
  border: none;
  border-radius: 6px;
  background: transparent;
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 12px;
  font-weight: 600;
  color: var(--mise-text-muted, #64748b);
  cursor: pointer;
}

.mise-people-pill--active {
  background: var(--mise-accent, #e85d04);
  color: #ffffff;
}

.mise-step-btn {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.12));
  background: var(--mise-surface, #ffffff);
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
}

.mise-people-custom {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 12px;
  font-weight: 700;
  color: var(--mise-accent, #e85d04);
}

.mise-recipe-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.mise-batch-tip {
  flex-basis: 100%;
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--mise-text-muted);
  padding-top: 6px;
  border-top: 1px dashed var(--mise-border);
}
</style>
