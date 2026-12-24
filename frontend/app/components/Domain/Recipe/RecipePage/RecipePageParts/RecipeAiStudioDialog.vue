<template>
  <v-dialog
    :model-value="modelValue"
    max-width="640"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <v-card class="mise-ai-dialog">
      <v-card-title class="d-flex align-center justify-space-between">
        <div class="d-flex align-center ga-2">
          <v-icon color="primary">
            {{ $miseIcons.sparkles }}
          </v-icon>
          <span>AI Recipe Studio</span>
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

      <v-tabs
        v-model="tab"
        color="primary"
        density="compact"
      >
        <v-tab value="cost">
          Nutrition & Cost
        </v-tab>
        <v-tab value="twist">
          Twist & Fork
        </v-tab>
        <v-tab value="organize">
          Organize & Clean
        </v-tab>
        <v-tab value="photo">
          Generate Photo
        </v-tab>
      </v-tabs>

      <v-divider />

      <v-card-text class="pa-5">
        <!-- Tab 1: Nutrition & Cost -->
        <div v-if="tab === 'cost'">
          <p class="text-body-2 text-medium-emphasis mb-3">
            Estimate per-serving macros and grocery cost for <strong>{{ recipe.name }}</strong>.
          </p>
          <v-btn
            color="primary"
            variant="flat"
            :loading="loading"
            :prepend-icon="$miseIcons.calculatorOutline"
            @click="runCost"
          >
            Estimate Nutrition & Cost
          </v-btn>

          <div
            v-if="costResult"
            class="mise-ai-result mt-4"
          >
            <div class="mise-kpi-grid">
              <div class="mise-kpi">
                <div class="mise-kpi__label">
                  TOTAL COST
                </div>
                <div class="mise-kpi__val">
                  ${{ costResult.estimatedTotalCostUsd.toFixed(2) }}
                </div>
              </div>
              <div class="mise-kpi">
                <div class="mise-kpi__label">
                  PER SERVING
                </div>
                <div class="mise-kpi__val">
                  ${{ costResult.estimatedCostPerServingUsd.toFixed(2) }}
                </div>
              </div>
              <div class="mise-kpi">
                <div class="mise-kpi__label">
                  CALORIES
                </div>
                <div class="mise-kpi__val">
                  {{ costResult.caloriesPerServing }} kcal
                </div>
              </div>
              <div class="mise-kpi">
                <div class="mise-kpi__label">
                  PROTEIN
                </div>
                <div class="mise-kpi__val">
                  {{ costResult.proteinG }}g
                </div>
              </div>
            </div>

            <div
              v-if="costResult.breakdown?.length"
              class="mt-3"
            >
              <div class="text-caption font-weight-bold mb-1">
                INGREDIENT BREAKDOWN
              </div>
              <div
                v-for="row in costResult.breakdown"
                :key="row.name"
                class="d-flex justify-space-between text-caption py-1 border-b"
              >
                <span class="text-truncate pr-2">{{ row.name }}</span>
                <span class="mise-mono">${{ row.estimatedCostUsd.toFixed(2) }} · {{ row.calories }} kcal</span>
              </div>
            </div>
          </div>
        </div>

        <!-- Tab 2: Twist & Fork -->
        <div v-else-if="tab === 'twist'">
          <v-text-field
            v-model="twistPrompt"
            label="How should we twist this recipe?"
            placeholder="e.g., Make it spicy, add bright citrus, or make it vegetarian"
            variant="outlined"
            density="comfortable"
            hide-details
          />
          <div class="d-flex flex-wrap ga-2 mt-3 mb-4">
            <v-chip
              v-for="preset in ['Add bright citrus', 'Make it spicy', 'Make it vegetarian', 'Boost protein']"
              :key="preset"
              size="small"
              variant="outlined"
              @click="twistPrompt = preset"
            >
              {{ preset }}
            </v-chip>
          </div>
          <v-btn
            color="primary"
            variant="flat"
            :loading="loading"
            :disabled="!twistPrompt.trim()"
            :prepend-icon="$miseIcons.sourceFork"
            @click="runTwist"
          >
            Preview Twist
          </v-btn>

          <div
            v-if="twistResult"
            class="mise-ai-result mt-4"
          >
            <div class="font-weight-bold mb-1">
              {{ twistResult.suggestedTitle }}
            </div>
            <p class="text-body-2 text-medium-emphasis mb-2">
              {{ twistResult.notes }}
            </p>
            <div
              v-if="twistResult.addedIngredients.length"
              class="text-caption font-weight-bold mt-2"
            >
              ADDED INGREDIENTS
            </div>
            <ul class="pl-5 text-body-2">
              <li
                v-for="ing in twistResult.addedIngredients"
                :key="ing"
              >
                {{ ing }}
              </li>
            </ul>
            <div
              v-if="twistResult.addedSteps.length"
              class="text-caption font-weight-bold mt-2"
            >
              ADDED STEPS
            </div>
            <ul class="pl-5 text-body-2">
              <li
                v-for="st in twistResult.addedSteps"
                :key="st"
              >
                {{ st }}
              </li>
            </ul>
            <div class="d-flex justify-end mt-3">
              <v-btn
                color="primary"
                variant="flat"
                size="small"
                :loading="forking"
                :prepend-icon="$miseIcons.sourceFork"
                @click="saveTwistFork"
              >
                Save as New Recipe (Fork)
              </v-btn>
            </div>
          </div>
        </div>

        <!-- Tab 3: Organize & Clean -->
        <div v-else-if="tab === 'organize'">
          <p class="text-body-2 text-medium-emphasis mb-3">
            Parse unparsed quantities/units so scaling works cleanly, detect step durations, and link ingredients to steps for Cook Mode.
          </p>
          <div class="d-flex flex-wrap ga-2">
            <v-btn
              color="primary"
              variant="flat"
              :loading="fixingIngredients"
              :prepend-icon="$miseIcons.sparkles"
              @click="fixUnscaledIngredients"
            >
              Parse &amp; Fix Ingredients
            </v-btn>
            <v-btn
              color="primary"
              variant="tonal"
              :loading="loading"
              :prepend-icon="$miseIcons.autoFix"
              @click="runOrganize"
            >
              Analyze Steps &amp; Timers
            </v-btn>
          </div>

          <v-alert
            v-if="fixMessage"
            :type="fixError ? 'warning' : 'success'"
            variant="tonal"
            density="compact"
            class="mt-4"
          >
            {{ fixMessage }}
          </v-alert>

          <div
            v-if="organizeResult"
            class="mise-ai-result mt-4"
          >
            <div class="text-caption font-weight-bold mb-2">
              SUGGESTED FIXES ({{ organizeResult.fixes.length }}) · STEP LINKS ({{ organizeResult.stepLinks.length }})
            </div>
            <div
              v-if="organizeResult.fixes.length === 0"
              class="text-body-2 text-medium-emphasis"
            >
              Ingredients look clean! {{ organizeResult.stepLinks.length }} steps analyzed for Cook Mode linking.
            </div>
            <ul
              v-else
              class="pl-5 text-body-2"
            >
              <li
                v-for="(fix, i) in organizeResult.fixes"
                :key="i"
              >
                <code>{{ fix.original }}</code> → <strong>{{ fix.normalizedFood }}</strong> ({{ fix.reason }})
              </li>
            </ul>
            <div class="d-flex justify-end mt-3">
              <v-btn
                color="primary"
                variant="flat"
                size="small"
                :loading="applyingOrg"
                :disabled="organizeResult.applied"
                :prepend-icon="$miseIcons.check"
                @click="applyOrganize"
              >
                {{ organizeResult.applied ? "Applied ✓" : "Apply Step Timers & Fixes" }}
              </v-btn>
            </div>
          </div>
        </div>

        <!-- Tab 4: Generate Photo -->
        <div v-else-if="tab === 'photo'">
          <p class="text-body-2 text-medium-emphasis mb-3">
            Generates a photo with the gpt-image-1 model, using the key and base URL of the default AI provider in Group Settings. That provider must offer OpenAI's image API.
          </p>
          <v-btn-toggle
            v-model="photoStyle"
            mandatory
            density="compact"
            variant="outlined"
            class="mb-4"
          >
            <v-btn value="editorial">
              Editorial
            </v-btn>
            <v-btn value="moody">
              Moody
            </v-btn>
            <v-btn value="daylight">
              Daylight
            </v-btn>
          </v-btn-toggle>
          <div>
            <v-btn
              color="primary"
              variant="flat"
              :loading="loading"
              :prepend-icon="$miseIcons.imageAutoAdjust"
              @click="runPhoto"
            >
              Generate Photo with OpenAI
            </v-btn>
          </div>
          <v-alert
            v-if="photoMessage"
            :type="photoError ? 'warning' : 'success'"
            variant="tonal"
            density="compact"
            class="mt-4"
          >
            {{ photoMessage }}
          </v-alert>
        </div>
      </v-card-text>
    </v-card>
  </v-dialog>
</template>

<script setup lang="ts">
import {
  useMiseAiApi,
  type RecipeNutritionCostOut,
  type RecipeOrganizeOut,
  type RecipeTwistOut,
} from "~/lib/api/user/mise-ai";
import type { Recipe } from "~/lib/api/types/recipe";

interface Props {
  modelValue: boolean;
  recipe: Recipe;
  initialTab?: "cost" | "twist" | "organize" | "photo";
}

const props = withDefaults(defineProps<Props>(), {
  initialTab: "cost",
});

const emit = defineEmits<{
  "update:modelValue": [val: boolean];
  "recipe-updated": [recipe: Recipe];
}>();

const aiApi = useMiseAiApi();
const auth = useMealieAuth();
const router = useRouter();
const route = useRoute();
const tab = ref<"cost" | "twist" | "organize" | "photo">(props.initialTab);
const loading = ref(false);
const forking = ref(false);
const applyingOrg = ref(false);
const fixingIngredients = ref(false);
const fixMessage = ref("");
const fixError = ref(false);

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      tab.value = props.initialTab;
      fixMessage.value = "";
      fixError.value = false;
    }
  },
);

const costResult = ref<RecipeNutritionCostOut | null>(null);
const twistPrompt = ref("");
const twistResult = ref<RecipeTwistOut | null>(null);
const organizeResult = ref<RecipeOrganizeOut | null>(null);
const photoStyle = ref<"editorial" | "moody" | "daylight">("editorial");
const photoMessage = ref("");
const photoError = ref(false);

async function runCost() {
  if (!props.recipe.slug) return;
  loading.value = true;
  try {
    costResult.value = await aiApi.computeNutritionCost(props.recipe.slug);
  }
  finally {
    loading.value = false;
  }
}

async function runTwist() {
  if (!props.recipe.slug || !twistPrompt.value.trim()) return;
  loading.value = true;
  try {
    twistResult.value = await aiApi.twistRecipe(props.recipe.slug, twistPrompt.value.trim());
  }
  finally {
    loading.value = false;
  }
}

async function runOrganize() {
  if (!props.recipe.slug) return;
  loading.value = true;
  try {
    organizeResult.value = await aiApi.organizeRecipe(props.recipe.slug);
  }
  finally {
    loading.value = false;
  }
}

async function fixUnscaledIngredients() {
  if (!props.recipe.slug || !auth.loggedIn.value) return;
  const origList = props.recipe.recipeIngredient || [];
  if (!origList.length) return;

  fixingIngredients.value = true;
  fixMessage.value = "";
  fixError.value = false;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;

  try {
    const rawLines = origList.map(i => (i.originalText || i.note || i.display || "").trim());
    let parsed: Array<{ ingredient: Record<string, any> }> | null = null;

    // Try OpenAI parser first if configured, fall back cleanly to Mealie's NLP/Brute parser
    for (const parserName of ["openai", "nlp", "brute"] as const) {
      try {
        const res = await $fetch<Array<{ ingredient: Record<string, any> }>>("/api/parser/ingredients", {
          method: "POST",
          body: { parser: parserName, ingredients: rawLines },
          headers,
        });
        if (Array.isArray(res) && res.length === origList.length) {
          parsed = res;
          break;
        }
      }
      catch {
        // Try next parser
      }
    }

    if (!parsed) {
      fixError.value = true;
      fixMessage.value = "Could not parse ingredients right now. Try editing the recipe manually.";
      return;
    }

    const updatedIngredients = origList.map((orig, idx) => {
      const p = parsed![idx]?.ingredient || {};
      return {
        ...orig,
        quantity: p.quantity ?? orig.quantity ?? 0,
        unit: p.unit ?? orig.unit ?? null,
        food: p.food ?? orig.food ?? null,
        note: p.note ?? "",
        originalText: orig.originalText || rawLines[idx],
        disableAmount: false,
      };
    });

    const saved = await $fetch<Recipe>(`/api/recipes/${props.recipe.slug}`, {
      method: "PATCH",
      body: { recipeIngredient: updatedIngredients },
      headers,
    });
    emit("recipe-updated", saved);
    fixMessage.value = `Parsed and updated ${updatedIngredients.length} ingredients — scaling is now ready!`;
  }
  catch {
    fixError.value = true;
    fixMessage.value = "Failed to save parsed ingredients.";
  }
  finally {
    fixingIngredients.value = false;
  }
}

async function applyOrganize() {
  if (!props.recipe.slug) return;
  applyingOrg.value = true;
  try {
    organizeResult.value = await $fetch<RecipeOrganizeOut>(
      `/api/ai/recipes/${props.recipe.slug}/organize`,
      {
        method: "POST",
        params: { apply: true },
        headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
      },
    );
  }
  finally {
    applyingOrg.value = false;
  }
}

async function saveTwistFork() {
  if (!twistResult.value || !auth.loggedIn.value) return;
  forking.value = true;
  const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
  try {
    const newSlug = await $fetch<string>("/api/recipes", {
      method: "POST",
      body: { name: twistResult.value.suggestedTitle },
      headers,
    });
    if (newSlug) {
      const existingIngs = (props.recipe.recipeIngredient || []).map(i => ({
        quantity: i.quantity,
        note: i.display || i.note || i.food?.name || "",
      }));
      const addedIngs = twistResult.value.addedIngredients.map(txt => ({ note: txt }));
      const existingSteps = (props.recipe.recipeInstructions || []).map(s => ({ title: s.title, text: s.text }));
      const addedSteps = twistResult.value.addedSteps.map(txt => ({ text: txt }));
      await $fetch(`/api/recipes/${newSlug}`, {
        method: "PATCH",
        body: {
          description: twistResult.value.notes || props.recipe.description,
          recipeIngredient: [...existingIngs, ...addedIngs],
          recipeInstructions: [...existingSteps, ...addedSteps],
        },
        headers,
      });
      const gSlug = (route.params.groupSlug as string) || auth.user.value?.groupSlug || "home";
      router.push(`/g/${gSlug}/r/${newSlug}`);
    }
  }
  finally {
    forking.value = false;
  }
}

async function runPhoto() {
  if (!props.recipe.slug) return;
  loading.value = true;
  photoMessage.value = "";
  photoError.value = false;
  try {
    const res = await aiApi.generateImage(props.recipe.slug, photoStyle.value);
    photoMessage.value = res.imageUpdated
      ? "Photo generated and saved! Refresh to view."
      : "No image was returned.";
  }
  catch (err: any) {
    photoError.value = true;
    photoMessage.value = err?.data?.detail || `Photo generation failed${err?.statusCode ? ` (HTTP ${err.statusCode})` : ""}. Test your AI provider in Group Settings.`;
  }
  finally {
    loading.value = false;
  }
}
</script>

<style scoped>
.mise-ai-result {
  padding: 14px;
  border-radius: 10px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  background: var(--mise-surface-2, #f8fafc);
}

.mise-kpi-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 10px;
}

.mise-kpi {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--mise-surface, #ffffff);
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
}

.mise-kpi__label {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 10px;
  color: var(--mise-text-muted, #64748b);
}

.mise-kpi__val {
  font-size: 18px;
  font-weight: 700;
  margin-top: 2px;
}
</style>
