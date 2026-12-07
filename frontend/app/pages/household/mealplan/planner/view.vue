<template>
  <div class="planner-view" :class="{ 'is-dragging': dragging }">
    <GroupMealPlanEntryDialog
      v-model="dialog.open"
      :entry="dialog.entry"
      :date="dialog.date"
      :end-date="dialog.endDate"
      @create="actions.createOne($event)"
      @update="actions.updateOne($event)"
    />

    <MealPlanMonthGrid
      v-if="layout === 'grid'"
      :weeks="gridWeeks"
      :days="dayByKey"
      :weeks-with-meals="planned.weeks"
      :range="selection.range"
      :compact="!$vuetify.display.smAndUp"
    />
    <MealPlanWeekColumns
      v-else-if="layout === 'columns'"
      :days="planned.days"
      :weeks-with-meals="planned.weeks"
      :agenda="!$vuetify.display.mdAndUp"
    />
    <div v-else-if="today" class="day-layout">
      <div class="d-flex align-center ga-2 mb-2">
        <span class="text-h6" :class="{ 'text-primary': isToday(today.date), 'text-medium-emphasis': isPast(today) }">
          {{ dayTitle }}
        </span>
        <v-spacer />
        <MealPlanDayActions :day="today.date" :meals="today.meals" size="default" />
      </div>
      <MealPlanMealList :plan="today" density="card" :past="isPast(today)" show-types />

      <section v-for="week in planned.weeks" :key="planKey(week)" class="week-band mt-6 pa-2">
        <div class="d-flex align-center ga-2 mb-1">
          <span class="text-subtitle-2 ps-1">{{ $t("meal-plan.whole-week") }}</span>
          <span class="text-caption text-medium-emphasis">{{ $d(week.date, "short") }} - {{ $d(week.endDate!, "short") }}</span>
          <v-spacer />
          <MealPlanDayActions :day="week.date" :end-date="week.endDate" :meals="week.meals" />
        </div>
        <MealPlanMealList :plan="week" density="card" :past="isPast(week)" />
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { useMediaQuery } from "@vueuse/core";
import { format, isToday } from "date-fns";
import GroupMealPlanEntryDialog from "~/components/Domain/Household/GroupMealPlanEntryDialog.vue";
import MealPlanDayActions from "~/components/Domain/Mealplan/MealPlanDayActions.vue";
import MealPlanMealList from "~/components/Domain/Mealplan/MealPlanMealList.vue";
import MealPlanMonthGrid from "~/components/Domain/Mealplan/MealPlanMonthGrid.vue";
import MealPlanWeekColumns from "~/components/Domain/Mealplan/MealPlanWeekColumns.vue";
import type { MealsByDate, useMealplans } from "~/composables/use-group-mealplan";
import { MEAL_PLAN_CALENDAR, groupMeals, isPast } from "~/composables/use-mealplan-calendar";
import { planKey, useMealPlanDrag } from "~/composables/use-mealplan-drag";
import type { PlannerSelection } from "~/composables/use-mealplan-range-calendar";
import { getGridWeeks, getLayout, getLoadRange } from "~/composables/use-mealplan-range-calendar";
import type { PlanEntryOut } from "~/lib/api/types/meal-plan";

const props = defineProps<{
  selection: PlannerSelection;
  firstDayOfWeek: number;
  mealplans: PlanEntryOut[] | null | undefined;
  actions: ReturnType<typeof useMealplans>["actions"];
  openDay: (date: Date) => void;
}>();

const i18n = useI18n();

const layout = computed(() => getLayout(props.selection));
const gridWeeks = computed(() => getGridWeeks(props.selection, props.firstDayOfWeek));

const planned = computed(() => groupMeals(
  props.mealplans ?? [],
  getLoadRange(props.selection, props.firstDayOfWeek),
  props.firstDayOfWeek,
));
const dayByKey = computed(() => new Map(planned.value.days.map(day => [format(day.date, "yyyy-MM-dd"), day])));
const today = computed(() => planned.value.days[0]);
const dayTitle = computed(() => today.value
  ? new Intl.DateTimeFormat(i18n.locale.value, { weekday: "long", month: "long", day: "numeric" }).format(today.value.date)
  : "");

// Drags are saved against one list of every day and week on screen
const plans = computed<MealsByDate[]>(() => [...planned.value.days, ...planned.value.weeks]);
const planIndex = computed(() => new Map(plans.value.map((plan, index) => [planKey(plan), index])));
const { lists, dragging, onStart, onEnd } = useMealPlanDrag(() => plans.value, props.actions);
const coarsePointer = useMediaQuery("(pointer: coarse)");

const dialog = reactive({
  open: false,
  entry: null as PlanEntryOut | null,
  date: null as Date | null,
  endDate: null as Date | null,
});

provide(MEAL_PLAN_CALENDAR, {
  actions: props.actions,
  lists,
  dragging,
  onStart,
  onEnd,
  indexOf: plan => planIndex.value.get(planKey(plan)) ?? -1,
  coarsePointer,
  editMeal(meal) {
    if (!meal.entryType) return;
    dialog.entry = meal;
    dialog.date = null;
    dialog.endDate = null;
    dialog.open = true;
  },
  createMeal(date, endDate = null) {
    dialog.entry = null;
    dialog.date = date;
    dialog.endDate = endDate;
    dialog.open = true;
  },
  openDay: date => props.openDay(date),
});
</script>

<style scoped>
.day-layout {
  max-width: 48rem;
}

.week-band {
  border-radius: 8px;
  background-color: rgba(var(--v-theme-primary), 0.06);
}

/* during a drag, every list that takes a drop shows its outline; the height stays, so nothing moves */
.is-dragging :deep(.meal-list) {
  outline: 2px dashed rgba(var(--v-theme-primary), 0.3);
  outline-offset: -2px;
  border-radius: 4px;
}
</style>
