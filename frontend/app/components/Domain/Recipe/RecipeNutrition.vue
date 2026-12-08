<template>
  <div v-if="valueNotNull || edit">
    <!-- Edit Mode -->
    <v-card
      v-if="edit"
      class="mt-2"
    >
      <v-card-title class="pt-2 pb-0">
        {{ $t("recipe.nutrition") }}
      </v-card-title>
      <v-card-subtitle class="pb-1">
        {{ $t("recipe.per-serving") }}
      </v-card-subtitle>
      <v-divider class="mx-2 my-1" />
      <v-card-text>
        <div
          v-for="(item, key, index) in modelValue"
          :key="index"
        >
          <v-number-input
            v-if="labels[key]"
            :model-value="parseNutritionValue(modelValue[key])"
            :label="labels[key].label"
            :suffix="labels[key].suffix"
            density="compact"
            autocomplete="off"
            variant="underlined"
            inset
            :precision="null"
            :min="0"
            @update:model-value="updateValue(key, $event)"
          />
        </div>
      </v-card-text>
    </v-card>

    <!-- Viewer Mode: Authentic FDA-Style Nutrition Facts Label -->
    <div
      v-else-if="showViewer"
      class="mise-nf-label mt-2"
      aria-label="Nutrition Facts"
    >
      <div class="mise-nf-title">
        Nutrition Facts
      </div>
      <div class="mise-nf-serving">
        {{ $t("recipe.per-serving") }}
      </div>

      <div class="mise-nf-bar mise-nf-bar--thick" />

      <div class="mise-nf-cal-row">
        <div>
          <div class="mise-nf-cal-sub">
            Amount per serving
          </div>
          <div class="mise-nf-cal-label">
            Calories
          </div>
        </div>
        <div class="mise-nf-cal-val mise-mono">
          {{ formatNum(modelValue.calories) || "—" }}
        </div>
      </div>

      <div class="mise-nf-bar mise-nf-bar--med" />

      <div class="mise-nf-dv-head">
        % Daily Value*
      </div>

      <div
        v-for="row in nutrientRows"
        :key="row.key"
        class="mise-nf-row"
        :class="{
          'mise-nf-row--indent': row.indent,
          'mise-nf-row--protein': row.key === 'proteinContent',
        }"
      >
        <div class="mise-nf-row__left">
          <span :class="{ 'mise-nf-bold': !row.indent }">{{ row.label }}</span>
          <span class="mise-nf-amt mise-mono">{{ row.display }}</span>
        </div>
        <div
          v-if="row.dv !== null"
          class="mise-nf-dv mise-mono"
        >
          {{ row.dv }}%
        </div>
      </div>

      <div class="mise-nf-bar mise-nf-bar--med mt-1" />

      <div class="mise-nf-foot">
        * Percent Daily Values are based on a 2,000 calorie diet.
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { parseNutritionValue, useNutritionLabels } from "~/composables/recipes";
import type { Nutrition } from "~/lib/api/types/recipe";

interface Props {
  edit?: boolean;
}
const props = withDefaults(defineProps<Props>(), {
  edit: true,
});

const modelValue = defineModel<Nutrition>({ required: true });

const { labels } = useNutritionLabels();

const valueNotNull = computed(() => {
  if (!modelValue.value) return false;
  return Object.values(modelValue.value).some(v => v !== null && v !== undefined && String(v).trim() !== "");
});

const showViewer = computed(() => !props.edit && valueNotNull.value);

function updateValue(key: number | string, value: number | null) {
  modelValue.value = { ...modelValue.value, [key]: value?.toString() ?? null };
}

function formatNum(raw?: string | null): string {
  if (!raw) return "";
  const num = parseNutritionValue(raw);
  if (num === null || Number.isNaN(num)) return raw.trim();
  return Number.isInteger(num) ? String(num) : num.toFixed(1).replace(/\.0$/, "");
}

interface NutrientSpec {
  key: keyof Nutrition;
  label: string;
  unit: string;
  dailyValue?: number;
  indent?: boolean;
}

const FDA_ROWS: NutrientSpec[] = [
  { key: "fatContent", label: "Total Fat", unit: "g", dailyValue: 78 },
  { key: "saturatedFatContent", label: "Saturated Fat", unit: "g", dailyValue: 20, indent: true },
  { key: "transFatContent", label: "Trans Fat", unit: "g", indent: true },
  { key: "unsaturatedFatContent", label: "Unsaturated Fat", unit: "g", indent: true },
  { key: "cholesterolContent", label: "Cholesterol", unit: "mg", dailyValue: 300 },
  { key: "sodiumContent", label: "Sodium", unit: "mg", dailyValue: 2300 },
  { key: "carbohydrateContent", label: "Total Carbohydrate", unit: "g", dailyValue: 275 },
  { key: "fiberContent", label: "Dietary Fiber", unit: "g", dailyValue: 28, indent: true },
  { key: "sugarContent", label: "Total Sugars", unit: "g", indent: true },
  { key: "proteinContent", label: "Protein", unit: "g", dailyValue: 50 },
];

const nutrientRows = computed(() => {
  const n = modelValue.value;
  if (!n) return [];
  return FDA_ROWS.flatMap((spec) => {
    const raw = n[spec.key];
    if (!raw || !String(raw).trim()) return [];
    const num = parseNutritionValue(raw);
    const formatted = formatNum(raw);
    const display = /[a-z]/i.test(formatted) ? formatted : `${formatted}${spec.unit}`;
    const dv = spec.dailyValue && num !== null ? Math.round((num / spec.dailyValue) * 100) : null;
    return [{
      key: spec.key,
      label: spec.label,
      display,
      dv,
      indent: Boolean(spec.indent),
    }];
  });
});
</script>

<style lang="scss" scoped>
.mise-nf-label {
  background: var(--mise-surface);
  color: var(--mise-text);
  border: 1.5px solid var(--mise-text);
  border-radius: 6px;
  padding: 12px 14px 10px;
  font-family: var(--mise-sans);
  line-height: 1.25;
}

.mise-nf-title {
  font-size: 24px;
  font-weight: 900;
  letter-spacing: -0.03em;
  line-height: 1.05;
}

.mise-nf-serving {
  font-size: 12px;
  color: var(--mise-text-muted);
  margin-top: 3px;
  margin-bottom: 6px;
}

.mise-nf-bar {
  width: 100%;
  background: var(--mise-text);
}

.mise-nf-bar--thick {
  height: 8px;
  margin-bottom: 6px;
}

.mise-nf-bar--med {
  height: 4px;
  margin: 5px 0;
}

.mise-nf-cal-row {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 8px;
  padding: 2px 0;
}

.mise-nf-cal-sub {
  font-size: 10.5px;
  font-weight: 700;
  text-transform: uppercase;
  letter-spacing: 0.03em;
}

.mise-nf-cal-label {
  font-size: 22px;
  font-weight: 900;
  letter-spacing: -0.02em;
  line-height: 1.05;
}

.mise-nf-cal-val {
  font-size: 30px;
  font-weight: 800;
  line-height: 1;
  letter-spacing: -0.03em;
}

.mise-nf-dv-head {
  text-align: right;
  font-size: 11px;
  font-weight: 700;
  padding-bottom: 4px;
  border-bottom: 1px solid var(--mise-border-strong);
}

.mise-nf-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  padding: 4px 0;
  font-size: 12.5px;
  border-bottom: 1px solid var(--mise-border);
}

.mise-nf-row:last-of-type {
  border-bottom: none;
}

.mise-nf-row--indent {
  padding-left: 14px;
  color: var(--mise-text-muted);
}

.mise-nf-row--protein .mise-nf-bold,
.mise-nf-row--protein .mise-nf-dv {
  color: var(--mise-text);
}

.mise-nf-row__left {
  display: flex;
  align-items: baseline;
  gap: 5px;
}

.mise-nf-bold {
  font-weight: 700;
}

.mise-nf-amt {
  font-size: 12px;
  color: var(--mise-text-muted);
}

.mise-nf-dv {
  font-size: 12px;
  font-weight: 700;
}

.mise-nf-foot {
  font-size: 10px;
  color: var(--mise-text-muted);
  line-height: 1.35;
  margin-top: 6px;
}
</style>
