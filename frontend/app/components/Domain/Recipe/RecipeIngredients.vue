<template>
  <div v-if="value && value.length > 0">
    <div
      v-if="!isCookMode"
      class="d-flex justify-start"
    >
      <h2 class="mt-1 text-h5 font-weight-medium opacity-80">
        {{ $t("recipe.ingredients") }}
      </h2>
      <AppButtonCopy
        btn-class="ml-auto"
        :copy-text="ingredientCopyText"
      />
    </div>
    <div>
      <div
        v-for="(ingredient, index) in value"
        :key="'ingredient' + index"
      >
        <h3
          v-if="showTitleEditor[index]"
          class="mt-4 mb-0"
        >
          {{ ingredient.title }}
        </h3>
        <v-divider v-if="showTitleEditor[index]" class="my-2" />
        <v-list-item
          density="compact"
          class="px-0 py-1 ingredient-list-item"
          @click.stop="toggleChecked(index)"
        >
          <template #prepend>
            <v-checkbox
              :model-value="isChecked(index)"
              :aria-label="parseIngredientText(ingredient, scale, false)"
              hide-details
              class="pt-0 mt-0"
              color="secondary"
              density="comfortable"
              @click.stop
              @update:model-value="setChecked(index, !!$event)"
            />
          </template>
          <v-list-item-title>
            <div class="d-flex align-center ga-2 flex-wrap">
              <RecipeIngredientListItem
                :ingredient="ingredient"
                :scale="scale"
                show-substitutions
              />
              <button
                v-if="isUnscaledWarning(ingredient)"
                type="button"
                class="mise-unscaled-warn"
                title="This ingredient didn't scale cleanly — click to fix with AI"
                aria-label="Ingredient did not scale; click to fix with AI"
                @click.stop="emit('fix-unscaled', ingredient)"
              >
                <v-icon size="15">
                  {{ $miseIcons.alertOutline }}
                </v-icon>
                <span>Fix</span>
              </button>
            </div>
          </v-list-item-title>
        </v-list-item>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import RecipeIngredientListItem from "./RecipeIngredientListItem.vue";
import { useSessionStorage } from "@vueuse/core";
import { useIngredientTextParser } from "~/composables/recipes";
import type { RecipeIngredient } from "~/lib/api/types/recipe";

interface Props {
  value?: RecipeIngredient[];
  scale?: number;
  isCookMode?: boolean;
  storageKey?: string;
}
const props = withDefaults(defineProps<Props>(), {
  value: () => [],
  scale: 1,
  isCookMode: false,
  storageKey: undefined,
});

const emit = defineEmits<{
  "fix-unscaled": [ingredient: RecipeIngredient];
}>();

const LEADING_AMOUNT_RE = /^\s*(?:\d+(?:[.,/]\d+)?|[¼½¾⅐⅑⅒⅓⅔⅕⅖⅗⅘⅙⅚⅛⅜⅝⅞]|[⁰¹²³⁴⁵⁶⁷⁸⁹]+\s*[/⁄]\s*[₀₁₂₃₄₅₆₇₈₉]+)/;

function isUnscaledWarning(ingredient: RecipeIngredient): boolean {
  if (Math.abs((props.scale ?? 1) - 1) < 0.001) return false;
  const qty = ingredient.quantity ?? 0;
  const rawNote = (ingredient.note || "").trim();
  const rawText = (ingredient.note || ingredient.display || ingredient.originalText || "").trim();
  // Case 1: unparsed quantity (0 or disabled) but text clearly starts with an amount
  if ((qty === 0 || ingredient.disableAmount) && LEADING_AMOUNT_RE.test(rawText)) {
    return true;
  }
  // Case 2: quantity exists but unit/food are missing and note ALSO starts with an amount (causes double-fraction)
  if (qty > 0 && !ingredient.unit && !ingredient.food && LEADING_AMOUNT_RE.test(rawNote)) {
    return true;
  }
  return false;
}

const { parseIngredientText } = useIngredientTextParser();

function validateTitle(title?: string | null) {
  return !(title === undefined || title === "" || title === null);
}

const transientChecked = ref<Record<string, boolean>>({});
const sessionChecked = props.storageKey
  ? useSessionStorage<Record<string, boolean>>(props.storageKey, {})
  : null;
const showTitleEditor = computed(() => props.value.map(x => validateTitle(x.title)));

const ingredientCopyText = computed(() => {
  const components: string[] = [];
  props.value.forEach((ingredient) => {
    if (ingredient.title) {
      if (components.length) {
        components.push("");
      }

      components.push(`[${ingredient.title}]`);
    }

    components.push(parseIngredientText(ingredient, props.scale, false));
  });

  return components.join("\n");
});

function toggleChecked(index: number) {
  setChecked(index, !isChecked(index));
}

function checkedState() {
  return sessionChecked?.value ?? transientChecked.value;
}

function checkedKey(index: number) {
  const referenceId = props.value[index]?.referenceId;
  return referenceId ? `ref:${referenceId}` : `idx:${index}`;
}

function isChecked(index: number) {
  return !!checkedState()[checkedKey(index)];
}

function setChecked(index: number, value: boolean) {
  const state = checkedState();
  state[checkedKey(index)] = value;

  if (sessionChecked) {
    sessionChecked.value = { ...state };
  }
  else {
    transientChecked.value = { ...state };
  }
}
</script>

<style>
.dense-markdown p {
  margin: auto !important;
}

/* vuetify clips both of these, which would swallow the substitution button's tap target
   where it reaches past the line of text */
.ingredient-list-item .v-list-item__content,
.ingredient-list-item .v-list-item-title {
  overflow: visible;
}

.ingredient-list-item {
  align-items: flex-start;
}

.ingredient-list-item .v-list-item__prepend,
.ingredient-list-item .v-list-item__content {
  align-self: flex-start;
}

.ingredient-list-item .v-selection-control {
  align-self: flex-start;
  margin-top: -9px;
}

.mise-unscaled-warn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1px 7px;
  border-radius: 999px;
  border: 1px solid rgba(245, 158, 11, 0.45);
  background: rgba(245, 158, 11, 0.14);
  color: #f59e0b;
  font-family: var(--mise-mono);
  font-size: 11px;
  font-weight: 600;
  line-height: 1.4;
  cursor: pointer;
  flex-shrink: 0;
}

.mise-unscaled-warn:hover {
  background: rgba(245, 158, 11, 0.25);
  border-color: #f59e0b;
}
</style>
