<template>
  <v-dialog
    :model-value="modelValue"
    fullscreen
    transition="dialog-bottom-transition"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <div class="mise-cockpit">
      <!-- Top Segmented Progress & Controls -->
      <header class="mise-cockpit__header">
        <div class="d-flex align-center ga-3 min-w-0">
          <v-btn
            icon
            size="small"
            variant="text"
            aria-label="Exit Cook Mode"
            @click="$emit('update:modelValue', false)"
          >
            <v-icon>{{ $miseIcons.close }}</v-icon>
          </v-btn>
          <div class="min-w-0">
            <div class="mise-cockpit__title text-truncate">
              {{ recipe.name }}
            </div>
            <div class="mise-cockpit__step-meta">
              Step {{ stepIdx + 1 }} of {{ Math.max(steps.length, 1) }}
              <span v-if="wakeLockActive"> · Screen Awake</span>
            </div>
          </div>
        </div>

        <div class="d-flex align-center ga-2">
          <v-btn
            size="small"
            variant="outlined"
            :prepend-icon="$miseIcons.timerPlusOutline"
            @click="addCustomTimer(5 * 60, 'Quick 5m')"
          >
            +5m Timer
          </v-btn>
          <v-btn
            v-if="stepIdx === steps.length - 1"
            color="primary"
            size="small"
            variant="flat"
            :prepend-icon="$miseIcons.check"
            @click="finishCooking"
          >
            Done Cooking
          </v-btn>
        </div>
      </header>

      <!-- Segmented progress bar -->
      <div class="mise-cockpit__progress">
        <button
          v-for="(s, idx) in steps"
          :key="s.id || idx"
          type="button"
          class="mise-cockpit__seg"
          :class="{
            'mise-cockpit__seg--done': idx < stepIdx,
            'mise-cockpit__seg--active': idx === stepIdx,
          }"
          :aria-label="`Go to step ${idx + 1}`"
          @click="stepIdx = idx"
        />
      </div>

      <!-- Main Split Cockpit -->
      <div class="mise-cockpit__body">
        <!-- Left Rail: Ingredients + Mid-Cook Pantry Pills -->
        <aside class="mise-cockpit__rail">
          <div class="mise-cockpit__rail-header">
            <span>INGREDIENTS</span>
            <span class="mise-mono">{{ Math.round(scale * 100) }}%</span>
          </div>

          <div class="mise-cockpit__ingredients">
            <div
              v-for="(ing, idx) in ingredients"
              :key="ing.referenceId || idx"
              class="mise-cockpit__ing"
              :class="{
                'mise-cockpit__ing--now': isIngredientInCurrentStep(ing),
                'mise-cockpit__ing--checked': checkedIngs.has(idx),
              }"
            >
              <label class="mise-cockpit__ing-main">
                <input
                  type="checkbox"
                  :checked="checkedIngs.has(idx)"
                  @change="toggleIng(idx)"
                >
                <span class="mise-cockpit__ing-text">
                  <span
                    v-if="isIngredientInCurrentStep(ing)"
                    class="mise-now-badge"
                  >NOW</span>
                  {{ formatIngredient(ing) }}
                </span>
              </label>

              <!-- Mid-cook Low / Out pantry quick pills + 1-tap Restock -->
              <div
                v-if="ing.food?.id"
                class="mise-pantry-pills"
              >
                <button
                  type="button"
                  class="mise-pill-mini"
                  :class="{ 'mise-pill-mini--low': pantryOverrides[ing.food.id] === 'low' }"
                  @click="setPantryStatus(ing.food.id, 'low')"
                >
                  Low
                </button>
                <button
                  type="button"
                  class="mise-pill-mini"
                  :class="{ 'mise-pill-mini--out': pantryOverrides[ing.food.id] === 'out' }"
                  @click="setPantryStatus(ing.food.id, 'out')"
                >
                  Out
                </button>
                <button
                  v-if="pantryOverrides[ing.food.id]"
                  type="button"
                  class="mise-pill-mini mise-pill-mini--restock"
                  :disabled="restockedIds.has(ing.food.id)"
                  @click="restockToShoppingList(ing.food.id, ing.food.name)"
                >
                  {{ restockedIds.has(ing.food.id) ? "Added ✓" : "+ List" }}
                </button>
              </div>
            </div>
          </div>
        </aside>

        <!-- Right Stage: Current Step + Peeks + Multi-Timer Dock -->
        <main class="mise-cockpit__stage">
          <div
            v-if="prevStep"
            class="mise-step-peek mise-step-peek--prev"
            @click="stepIdx = Math.max(0, stepIdx - 1)"
          >
            <span class="mise-mono">PREV · STEP {{ stepIdx }}</span>
            <p class="text-truncate mb-0">
              {{ prevStep.text }}
            </p>
          </div>

          <div
            v-if="currentStep"
            class="mise-step-current"
          >
            <div class="d-flex align-center justify-space-between ga-2 mb-3">
              <span class="mise-step-badge">STEP {{ stepIdx + 1 }}</span>
              <v-btn
                v-if="detectedStepSeconds"
                color="primary"
                variant="tonal"
                size="small"
                :prepend-icon="$miseIcons.timerOutline"
                @click="addCustomTimer(detectedStepSeconds, `Step ${stepIdx + 1}`)"
              >
                Start {{ formatDuration(detectedStepSeconds) }} Timer
              </v-btn>
            </div>
            <h2
              v-if="currentStep.title"
              class="mise-step-title"
            >
              {{ currentStep.title }}
            </h2>
            <p class="mise-step-text">
              {{ currentStep.text }}
            </p>
          </div>

          <div
            v-if="nextStep"
            class="mise-step-peek mise-step-peek--next"
            @click="stepIdx = Math.min(steps.length - 1, stepIdx + 1)"
          >
            <span class="mise-mono">NEXT · STEP {{ stepIdx + 2 }}</span>
            <p class="text-truncate mb-0">
              {{ nextStep.text }}
            </p>
          </div>

          <!-- Active Multi-Timer Dock -->
          <div
            v-if="timers.length > 0"
            class="mise-timer-dock"
          >
            <div
              v-for="t in timers"
              :key="t.id"
              class="mise-timer-chip"
              :class="{ 'mise-timer-chip--done': t.remaining === 0 }"
            >
              <span class="mise-timer-label">{{ t.label }}</span>
              <span class="mise-timer-val">{{ formatDuration(t.remaining) }}</span>
              <button
                type="button"
                class="mise-timer-btn"
                @click="t.running = !t.running"
              >
                {{ t.running ? "Pause" : "Resume" }}
              </button>
              <button
                type="button"
                class="mise-timer-btn"
                @click="t.remaining += 60"
              >
                +1m
              </button>
              <button
                type="button"
                class="mise-timer-btn"
                aria-label="Remove timer"
                @click="removeTimer(t.id)"
              >
                ×
              </button>
            </div>
          </div>

          <!-- Bottom Step Nav -->
          <div class="mise-cockpit__nav">
            <v-btn
              variant="outlined"
              size="large"
              :disabled="stepIdx <= 0"
              :prepend-icon="$miseIcons.chevronLeft"
              @click="stepIdx = Math.max(0, stepIdx - 1)"
            >
              Previous
            </v-btn>
            <v-btn
              v-if="stepIdx < steps.length - 1"
              color="primary"
              variant="flat"
              size="large"
              :append-icon="$miseIcons.chevronRight"
              @click="stepIdx = Math.min(steps.length - 1, stepIdx + 1)"
            >
              Next Step
            </v-btn>
            <v-btn
              v-else
              color="primary"
              variant="flat"
              size="large"
              :prepend-icon="$miseIcons.check"
              @click="finishCooking"
            >
              Finish & Close
            </v-btn>
          </div>
        </main>
      </div>
    </div>
  </v-dialog>
</template>

<script setup lang="ts">
import { ingredientAlternatives, useIngredientTextParser } from "~/composables/recipes/use-recipe-ingredients";
import { scaleIngredientSmart } from "~/composables/use-smart-scaling";
import type { Recipe, RecipeIngredient } from "~/lib/api/types/recipe";

interface Props {
  modelValue: boolean;
  recipe: Recipe;
  scale?: number;
}

const props = withDefaults(defineProps<Props>(), {
  scale: 1,
});

const emit = defineEmits<{
  "update:modelValue": [val: boolean];
}>();

const auth = useMealieAuth();

const stepIdx = ref(0);
const checkedIngs = ref<Set<number>>(new Set());
const pantryOverrides = ref<Record<string, "low" | "out">>({});
const restockedIds = ref<Set<string>>(new Set());
const wakeLockActive = ref(false);
let wakeLockSentinel: WakeLockSentinel | null = null;

interface CockpitTimer {
  id: number;
  label: string;
  remaining: number;
  running: boolean;
}
const timers = ref<CockpitTimer[]>([]);
let nextTimerId = 1;
let tickInterval: ReturnType<typeof setInterval> | null = null;

const steps = computed(() => props.recipe.recipeInstructions || []);
const ingredients = computed(() => props.recipe.recipeIngredient || []);
const currentStep = computed(() => steps.value[stepIdx.value] || null);
const prevStep = computed(() => (stepIdx.value > 0 ? steps.value[stepIdx.value - 1] : null));
const nextStep = computed(() => (stepIdx.value < steps.value.length - 1 ? steps.value[stepIdx.value + 1] : null));

const detectedStepSeconds = computed(() => {
  const step = currentStep.value as (typeof currentStep.value & { durationSeconds?: number | null }) | null;
  if (!step) return null;
  if (step.durationSeconds && step.durationSeconds > 0) return step.durationSeconds;
  const text = step.text || "";
  const m = /(\d+)\s*(hours?|hrs?|minutes?|mins?|seconds?|secs?)\b/i.exec(text);
  if (!m) return null;
  const val = Number(m[1]);
  const unit = m[2].toLowerCase();
  if (unit.startsWith("h")) return val * 3600;
  if (unit.startsWith("m")) return val * 60;
  return val;
});

function isIngredientInCurrentStep(ing: RecipeIngredient): boolean {
  const step = currentStep.value;
  if (!step) return false;
  if (ing.referenceId && step.ingredientReferences?.some(ref => ref.referenceId === ing.referenceId)) {
    return true;
  }
  const foodName = ing.food?.name?.toLowerCase();
  if (foodName && foodName.length >= 3 && (step.text || "").toLowerCase().includes(foodName)) {
    return true;
  }
  return false;
}

const { parseIngredientText } = useIngredientTextParser();

function formatIngredient(ing: RecipeIngredient): string {
  if (ingredientAlternatives(ing).length) return parseIngredientText(ing, props.scale, false);
  if (ing.quantity && ing.quantity > 0) {
    const scaled = scaleIngredientSmart(ing.quantity, ing.unit?.name, props.scale, ing.food?.name);
    const parts = [scaled.displayQuantity, scaled.unit, ing.food?.name, ing.note].filter(Boolean);
    return parts.join(" ");
  }
  return ing.display || ing.note || ing.food?.name || "";
}

function toggleIng(idx: number) {
  const next = new Set(checkedIngs.value);
  if (next.has(idx)) next.delete(idx);
  else next.add(idx);
  checkedIngs.value = next;
}

async function setPantryStatus(foodId: string, status: "low" | "out") {
  pantryOverrides.value = { ...pantryOverrides.value, [foodId]: status };
  if (!auth.loggedIn.value) return;
  try {
    await $fetch(`/api/households/pantry/${foodId}/status`, {
      method: "PUT",
      body: { status },
      headers: auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined,
    });
  }
  catch {
    // Non-blocking
  }
}

async function restockToShoppingList(foodId: string, foodName: string) {
  if (!auth.loggedIn.value) return;
  try {
    const headers = auth.token.value ? { Authorization: `Bearer ${auth.token.value}` } : undefined;
    const lists = await $fetch<{ items: Array<{ id: string }> }>("/api/households/shopping/lists", {
      params: { perPage: 1 },
      headers,
    });
    const targetId = lists.items?.[0]?.id;
    if (!targetId) return;
    await $fetch("/api/households/shopping/items", {
      method: "POST",
      body: { shoppingListId: targetId, foodId, note: foodName, quantity: 1 },
      headers,
    });
    const next = new Set(restockedIds.value);
    next.add(foodId);
    restockedIds.value = next;
  }
  catch {
    // Non-blocking
  }
}

function playTimerChime() {
  try {
    const AudioCtx = window.AudioContext || (window as any).webkitAudioContext;
    if (!AudioCtx) return;
    const ctx = new AudioCtx();
    const osc = ctx.createOscillator();
    const gain = ctx.createGain();
    osc.type = "sine";
    osc.frequency.value = 880;
    gain.gain.setValueAtTime(0.18, ctx.currentTime);
    gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.6);
    osc.connect(gain);
    gain.connect(ctx.destination);
    osc.start();
    osc.stop(ctx.currentTime + 0.6);
  }
  catch {
    // Ignore if autoplay blocked
  }
}

function addCustomTimer(seconds: number, label: string) {
  timers.value.push({
    id: nextTimerId++,
    label,
    remaining: seconds,
    running: true,
  });
}

function removeTimer(id: number) {
  timers.value = timers.value.filter(t => t.id !== id);
}

function formatDuration(totalSec: number): string {
  const h = Math.floor(totalSec / 3600);
  const m = Math.floor((totalSec % 3600) / 60);
  const s = totalSec % 60;
  if (h > 0) return `${h}:${String(m).padStart(2, "0")}:${String(s).padStart(2, "0")}`;
  return `${m}:${String(s).padStart(2, "0")}`;
}

function finishCooking() {
  emit("update:modelValue", false);
}

async function acquireWakeLock() {
  try {
    if ("wakeLock" in navigator) {
      wakeLockSentinel = await navigator.wakeLock.request("screen");
      wakeLockActive.value = true;
    }
  }
  catch {
    wakeLockActive.value = false;
  }
}

function releaseWakeLock() {
  if (wakeLockSentinel) {
    wakeLockSentinel.release().catch(() => {});
    wakeLockSentinel = null;
  }
  wakeLockActive.value = false;
}

watch(
  () => props.modelValue,
  (open) => {
    if (open) {
      stepIdx.value = 0;
      acquireWakeLock();
      if (!tickInterval) {
        tickInterval = setInterval(() => {
          for (const t of timers.value) {
            if (t.running && t.remaining > 0) {
              t.remaining -= 1;
              if (t.remaining === 0) {
                t.running = false;
                playTimerChime();
              }
            }
          }
        }, 1000);
      }
    }
    else {
      releaseWakeLock();
      if (tickInterval) {
        clearInterval(tickInterval);
        tickInterval = null;
      }
    }
  },
);

onUnmounted(() => {
  releaseWakeLock();
  if (tickInterval) clearInterval(tickInterval);
});
</script>

<style scoped>
.mise-cockpit {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: var(--mise-bg, #f5f6f8);
  color: var(--mise-text, #0f172a);
}

.mise-cockpit__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 20px;
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  background: var(--mise-surface, #ffffff);
}

.mise-cockpit__title {
  font-size: 16px;
  font-weight: 700;
}

.mise-cockpit__step-meta {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  color: var(--mise-text-muted, #64748b);
}

.mise-cockpit__progress {
  display: flex;
  gap: 4px;
  padding: 8px 20px;
  background: var(--mise-surface, #ffffff);
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
}

.mise-cockpit__seg {
  flex: 1;
  height: 6px;
  border-radius: 999px;
  border: none;
  background: var(--mise-surface-2, #e2e8f0);
  cursor: pointer;
}

.mise-cockpit__seg--done {
  background: rgba(232, 93, 4, 0.4);
}

.mise-cockpit__seg--active {
  background: var(--mise-accent, #e85d04);
}

.mise-cockpit__body {
  flex: 1;
  display: grid;
  grid-template-columns: 320px 1fr;
  overflow: hidden;
}

@media (max-width: 900px) {
  .mise-cockpit__body {
    grid-template-columns: 1fr;
    grid-template-rows: 1fr auto;
    overflow-y: auto;
  }
}

.mise-cockpit__rail {
  border-right: 1px solid var(--mise-border, rgba(15, 23, 42, 0.1));
  background: var(--mise-surface, #ffffff);
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.mise-cockpit__rail-header {
  display: flex;
  justify-content: space-between;
  padding: 12px 16px;
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
  font-weight: 600;
  color: var(--mise-text-muted, #64748b);
  border-bottom: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
}

.mise-cockpit__ingredients {
  flex: 1;
  overflow-y: auto;
  padding: 8px 12px;
}

.mise-cockpit__ing {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 10px;
  border-radius: 8px;
  margin-bottom: 4px;
  font-size: 14px;
}

.mise-cockpit__ing--now {
  background: rgba(232, 93, 4, 0.1);
  border: 1px solid rgba(232, 93, 4, 0.35);
}

.mise-cockpit__ing--checked .mise-cockpit__ing-text {
  text-decoration: line-through;
  opacity: 0.55;
}

.mise-cockpit__ing-main {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  cursor: pointer;
  flex: 1;
}

.mise-now-badge {
  display: inline-block;
  margin-right: 5px;
  padding: 1px 5px;
  border-radius: 4px;
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 10px;
  font-weight: 700;
  background: var(--mise-accent, #e85d04);
  color: #fff;
}

.mise-pantry-pills {
  display: flex;
  gap: 4px;
  flex-shrink: 0;
}

.mise-pill-mini {
  padding: 2px 6px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 600;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.16));
  background: transparent;
  color: var(--mise-text-muted, #64748b);
  cursor: pointer;
}

.mise-pill-mini--low {
  background: rgba(245, 158, 11, 0.18);
  border-color: #f59e0b;
  color: #b45309;
}

.mise-pill-mini--out {
  background: rgba(239, 68, 68, 0.16);
  border-color: #ef4444;
  color: #b91c1c;
}

.mise-pill-mini--restock {
  border-color: var(--mise-accent);
  color: var(--mise-accent);
  background: var(--mise-primary-soft);
}

.mise-cockpit__stage {
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  padding: 24px 32px;
  overflow-y: auto;
  gap: 18px;
}

.mise-step-peek {
  padding: 10px 14px;
  border-radius: 10px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.08));
  background: var(--mise-surface, #ffffff);
  opacity: 0.65;
  cursor: pointer;
  font-size: 13px;
}

.mise-step-current {
  padding: 28px;
  border-radius: 14px;
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.12));
  background: var(--mise-surface, #ffffff);
}

.mise-step-badge {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 12px;
  font-weight: 700;
  color: var(--mise-accent, #e85d04);
}

.mise-step-title {
  font-size: 20px;
  font-weight: 700;
  margin-bottom: 10px;
}

.mise-step-text {
  font-size: 22px;
  line-height: 1.55;
  margin: 0;
}

.mise-timer-dock {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.mise-timer-chip {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 12px;
  border-radius: 999px;
  background: var(--mise-surface, #ffffff);
  border: 1px solid var(--mise-border, rgba(15, 23, 42, 0.15));
  font-size: 13px;
}

.mise-timer-chip--done {
  border-color: var(--mise-accent, #e85d04);
  background: rgba(232, 93, 4, 0.14);
}

.mise-timer-val {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-weight: 700;
}

.mise-timer-btn {
  border: none;
  background: var(--mise-surface-2, #f1f5f9);
  border-radius: 6px;
  padding: 2px 7px;
  font-size: 11px;
  cursor: pointer;
}

.mise-cockpit__nav {
  display: flex;
  justify-content: space-between;
  gap: 12px;
}

.mise-mono {
  font-family: var(--mise-font-mono, ui-monospace, monospace);
  font-size: 11px;
}
</style>
