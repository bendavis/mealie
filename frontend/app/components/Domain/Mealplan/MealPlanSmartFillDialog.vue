<template>
  <v-dialog
    :model-value="modelValue"
    max-width="580"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <v-card>
      <v-card-title class="d-flex align-center justify-space-between">
        <div class="d-flex align-center ga-2">
          <v-icon color="primary">
            {{ $miseIcons.sparkles }}
          </v-icon>
          <span>Smart Fill Meal Plan</span>
        </div>
        <v-btn
          icon
          size="small"
          variant="text"
          @click="$emit('update:modelValue', false)"
        >
          <v-icon>{{ $miseIcons.close }}</v-icon>
        </v-btn>
      </v-card-title>

      <v-divider />

      <v-card-text class="pa-5">
        <p class="text-body-2 text-medium-emphasis mb-4">
          Suggests recipes for open days this week that reuse leftover ingredients from your planned meals to reduce waste and grocery cost.
        </p>

        <div
          v-if="loading"
          class="py-8 text-center text-medium-emphasis"
        >
          <v-progress-circular
            indeterminate
            color="primary"
            size="28"
            class="mb-2"
          />
          <div>Analyzing this week's ingredients...</div>
        </div>

        <div v-else-if="result">
          <div
            v-if="result.detectedLeftovers.length"
            class="mb-4"
          >
            <div class="mise-sf-label mb-1">
              DETECTED SINGLE-USE INGREDIENTS
            </div>
            <div class="d-flex flex-wrap ga-1">
              <v-chip
                v-for="item in result.detectedLeftovers"
                :key="item"
                size="x-small"
                variant="tonal"
                color="primary"
              >
                {{ item }}
              </v-chip>
            </div>
          </div>

          <div
            v-if="result.suggestions.length === 0"
            class="text-body-2 text-medium-emphasis py-4 text-center"
          >
            Your week is already filled or no additional recipes are available.
          </div>

          <div
            v-for="sug in result.suggestions"
            :key="`${sug.targetDate}-${sug.recipeId}`"
            class="mise-sf-card mb-3"
          >
            <div class="d-flex align-center justify-space-between ga-2">
              <div class="min-w-0">
                <div class="mise-sf-date">
                  {{ sug.targetDate }} · {{ sug.matchScore }}% match · Est. save ${{ sug.estimatedSavingsUsd.toFixed(2) }}
                </div>
                <div class="font-weight-bold text-truncate">
                  {{ sug.recipeName }}
                </div>
                <div
                  v-if="sug.reusedIngredients.length"
                  class="text-caption text-medium-emphasis"
                >
                  Reuses: {{ sug.reusedIngredients.join(", ") }}
                </div>
              </div>
              <v-btn
                color="primary"
                variant="tonal"
                size="small"
                :disabled="addedIds.has(sug.recipeId)"
                @click="addSuggestion(sug)"
              >
                {{ addedIds.has(sug.recipeId) ? "Added ✓" : "Add" }}
              </v-btn>
            </div>
          </div>
        </div>
      </v-card-text>
    </v-card>
  </v-dialog>
</template>

<script setup lang="ts">
import { useMiseAiApi, type SmartFillOut } from "~/lib/api/user/mise-ai";

interface Props {
  modelValue: boolean;
}

const props = defineProps<Props>();

const emit = defineEmits<{
  "update:modelValue": [val: boolean];
  "added": [];
}>();

const auth = useMealieAuth();
const aiApi = useMiseAiApi();

const loading = ref(false);
const result = ref<SmartFillOut | null>(null);
const addedIds = ref<Set<string>>(new Set());

async function loadSuggestions() {
  loading.value = true;
  try {
    result.value = await aiApi.smartFillMealplan();
  }
  catch {
    result.value = { detectedLeftovers: [], suggestions: [] };
  }
  finally {
    loading.value = false;
  }
}

async function addSuggestion(sug: SmartFillOut["suggestions"][number]) {
  try {
    await $fetch("/api/households/mealplans", {
      method: "POST",
      body: {
        date: sug.targetDate,
        entryType: "dinner",
        recipeId: sug.recipeId,
      },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
    const next = new Set(addedIds.value);
    next.add(sug.recipeId);
    addedIds.value = next;
    emit("added");
  }
  catch {
    // Non-blocking
  }
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      addedIds.value = new Set();
      loadSuggestions();
    }
  },
);
</script>

<style scoped>
.mise-sf-label {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 10px;
  font-weight: 700;
  color: var(--mise-text-muted, #64748b);
}

.mise-sf-card {
  padding: 12px 14px;
  border-radius: 10px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  background: var(--mise-surface-2, #f8fafc);
}

.mise-sf-date {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  color: var(--mise-accent, #e85d04);
}
</style>
