<template>
  <VueDraggable
    v-model="calendar.lists[key]!"
    tag="div"
    :group="{ name: 'meals', pull: past ? 'clone' : true, put: true }"
    :clone="copyMeal"
    class="meal-list"
    :class="[`meal-list--${density}`, { 'meal-list--row': row }]"
    :data-index="calendar.indexOf(plan)"
    :disabled="disabled"
    :handle="density === 'card' && calendar.coarsePointer.value ? '.meal-drag-handle' : undefined"
    filter=".v-btn:not(.meal-drag-handle), .v-chip, .v-rating, input"
    :prevent-on-filter="false"
    :delay="250"
    :delay-on-touch-only="true"
    draggable=".meal-list-item"
    ghost-class="meal-ghost"
    @start="calendar.onStart"
    @end="calendar.onEnd"
  >
    <div
      v-for="(meal, index) in meals"
      v-show="!limit || index < shownCount"
      :key="meal.id"
      :data-meal-id="meal.id"
      class="meal-list-item"
    >
      <p
        v-if="showTypes && meal.entryType && meal.entryType !== meals[index - 1]?.entryType"
        class="text-overline pt-2 my-0"
      >
        {{ getEntryTypeText(meal.entryType) }}
      </p>
      <MealPlanEntry :meal="meal" :density="density" :past="past" />
    </div>
    <!-- not a meal: Sortable skips it, so it never moves and never takes a drop position -->
    <button
      v-if="hiddenCount > 0"
      type="button"
      class="more-meals text-caption"
      @click="calendar.openDay(plan.date)"
    >
      {{ $t("meal-plan.more-meals", { count: hiddenCount }) }}
    </button>
  </VueDraggable>
</template>

<script setup lang="ts">
import { VueDraggable } from "vue-draggable-plus";
import MealPlanEntry from "~/components/Domain/Mealplan/MealPlanEntry.vue";
import type { MealsByDate } from "~/composables/use-group-mealplan";
import { getEntryTypeText } from "~/composables/use-group-mealplan";
import type { MealDensity } from "~/composables/use-mealplan-calendar";
import { useMealPlanCalendar } from "~/composables/use-mealplan-calendar";
import { copyMeal, planKey } from "~/composables/use-mealplan-drag";

const props = defineProps<{
  plan: MealsByDate;
  density: MealDensity;
  /** The day is over: a meal dragged from it is copied, not moved */
  past?: boolean;
  /** Shows at most this many meals and a "+n more" link to the day */
  limit?: number;
  /** Lays the meals out side by side instead of one under another */
  row?: boolean;
  /** Puts a heading over each run of meals of one type */
  showTypes?: boolean;
  disabled?: boolean;
}>();

const calendar = useMealPlanCalendar();

const key = computed(() => planKey(props.plan));
const meals = computed(() => calendar.lists[key.value] ?? []);
// With one meal over the limit, the meal fits where the link would go
const shownCount = computed(() => props.limit && meals.value.length > props.limit ? props.limit - 1 : meals.value.length);
const hiddenCount = computed(() => props.limit ? meals.value.length - shownCount.value : 0);
</script>

<style scoped>
.meal-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  flex-grow: 1;
  min-width: 0;
  /* an empty day still takes drops */
  min-height: 1.75rem;
}

.meal-list--line > .meal-list-item {
  display: flex;
  min-width: 0;
}

.meal-list--tile {
  gap: 0.375rem;
}

.meal-list--card {
  gap: 0.5rem;
  min-height: 3rem;
}

.meal-list--row {
  flex-direction: row;
  flex-wrap: wrap;
  align-items: center;
  align-content: flex-start;
}

.meal-list--row.meal-list--line > .meal-list-item {
  max-width: 14rem;
}

.meal-list--row.meal-list--tile > .meal-list-item {
  width: 10rem;
}

.more-meals {
  align-self: flex-start;
  padding: 0 0.25rem;
  border: 0;
  border-radius: 4px;
  background: none;
  color: rgb(var(--v-theme-primary));
  font-weight: 500;
  cursor: pointer;
}

.more-meals:hover,
.more-meals:focus-visible {
  background-color: rgba(var(--v-theme-primary), 0.1);
}

.meal-ghost {
  opacity: 0.4;
}
</style>
