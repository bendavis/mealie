<template>
  <div class="planner-view" :class="{ 'is-dragging': dragging }">
    <GroupMealPlanEntryDialog
      v-model="dialog.open"
      :entry="dialog.entry"
      :date="dialog.date"
      :end-date="dialog.endDate"
      :note="dialog.note"
      :default-entry-type="dialog.entryType"
      @create="actions.createOne($event)"
      @update="actions.updateOne($event)"
    />
    <MealPlanAddDialog
      v-model="adder.open"
      :date="adder.date"
      :end-date="adder.endDate"
      :actions="actions"
      @note="openNote"
    />
    <RecipeDialogAddToShoppingList
      v-if="shoppingLists"
      v-model="shoppingListDialog"
      :recipes="dayRecipes"
      :shopping-lists="shoppingLists"
      @list-created="addShoppingList"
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
      <div class="d-flex align-center ga-2 mb-3">
        <span class="text-h6" :class="{ 'text-primary': isToday(today.date), 'text-medium-emphasis': isPast(today) }">
          {{ dayTitle }}
        </span>
        <v-spacer />
        <v-btn
          :icon="$globals.icons.cartCheck"
          :aria-label="$t('meal-plan.add-day-to-list')"
          :title="$t('meal-plan.add-day-to-list')"
          :disabled="!dayRecipes.length"
          variant="text"
          @click="addAllToList"
        />
      </div>
      <!-- looks like a search field, and opens the search for this day -->
      <button type="button" class="add-field mb-4" @click="addMeal(today.date)">
        <v-icon :icon="$globals.icons.search" size="small" />
        <span>{{ $t("meal-plan.search-recipes-to-add") }}</span>
      </button>
      <MealPlanMealList :plan="today" density="card" :past="isPast(today)" show-types />

      <section
        v-for="week in planned.weeks"
        :key="planKey(week)"
        class="week-band mt-6 pa-2"
        @click="isFreeSpaceClick($event) && addMeal(week.date, week.endDate)"
      >
        <div class="d-flex align-center ga-2 mb-1 ps-1">
          <span class="text-subtitle-2">{{ $t("meal-plan.whole-week") }}</span>
          <span class="text-caption text-medium-emphasis">{{ $d(week.date, "short") }} - {{ $d(week.endDate!, "short") }}</span>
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
import MealPlanAddDialog from "~/components/Domain/Mealplan/MealPlanAddDialog.vue";
import MealPlanMealList from "~/components/Domain/Mealplan/MealPlanMealList.vue";
import MealPlanMonthGrid from "~/components/Domain/Mealplan/MealPlanMonthGrid.vue";
import MealPlanWeekColumns from "~/components/Domain/Mealplan/MealPlanWeekColumns.vue";
import RecipeDialogAddToShoppingList from "~/components/Domain/Recipe/RecipeDialogAddToShoppingList.vue";
import { useAddToShoppingListDialog } from "~/composables/shopping-list-page/use-add-to-shopping-list-dialog";
import type { MealsByDate, useMealplans } from "~/composables/use-group-mealplan";
import { getScaledRecipes } from "~/composables/use-group-mealplan";
import { MEAL_PLAN_CALENDAR, groupMeals, isFreeSpaceClick, isPast } from "~/composables/use-mealplan-calendar";
import { planKey, useMealPlanDrag } from "~/composables/use-mealplan-drag";
import type { PlannerSelection } from "~/composables/use-mealplan-range-calendar";
import { getGridWeeks, getLayout, getLoadRange } from "~/composables/use-mealplan-range-calendar";
import type { PlanEntryOut, PlanEntryType } from "~/lib/api/types/meal-plan";

const props = defineProps<{
  selection: PlannerSelection;
  firstDayOfWeek: number;
  mealplans: PlanEntryOut[] | null | undefined;
  actions: ReturnType<typeof useMealplans>["actions"];
  openDay: (date: Date) => void;
}>();

const i18n = useI18n();
const { shoppingLists, open: shoppingListDialog, addAllToList, addShoppingList } = useAddToShoppingListDialog();

const layout = computed(() => getLayout(props.selection));
const gridWeeks = computed(() => getGridWeeks(props.selection, props.firstDayOfWeek));

const planned = computed(() => groupMeals(
  props.mealplans ?? [],
  getLoadRange(props.selection, props.firstDayOfWeek),
  props.firstDayOfWeek,
));
const dayByKey = computed(() => new Map(planned.value.days.map(day => [format(day.date, "yyyy-MM-dd"), day])));
const today = computed(() => planned.value.days[0]);
const dayRecipes = computed(() => today.value ? getScaledRecipes(today.value.meals) : []);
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
  note: false,
  entryType: "dinner" as PlanEntryType,
});

const adder = reactive({
  open: false,
  date: null as Date | null,
  endDate: null as Date | null,
});

function addMeal(date: Date, endDate: Date | null = null) {
  adder.date = date;
  adder.endDate = endDate;
  adder.open = true;
}

/** "Add a note" in the search: the note form for the same day and meal type */
function openNote(entryType: PlanEntryType) {
  dialog.entry = null;
  dialog.date = adder.date;
  dialog.endDate = adder.endDate;
  dialog.note = true;
  dialog.entryType = entryType;
  dialog.open = true;
}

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
    dialog.note = false;
    dialog.open = true;
  },
  addMeal,
  openDay: date => props.openDay(date),
});
</script>

<style scoped>
.day-layout {
  max-width: 48rem;
}

.add-field {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  width: 100%;
  padding: 0.625rem 0.875rem;
  border: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
  border-radius: 999px;
  background: none;
  color: rgba(var(--v-theme-on-surface), var(--v-medium-emphasis-opacity));
  font: inherit;
  text-align: start;
  cursor: text;
}

.add-field:hover,
.add-field:focus-visible {
  border-color: rgb(var(--v-theme-primary));
}

.week-band {
  border-radius: 8px;
  background-color: rgba(var(--v-theme-primary), 0.06);
  cursor: pointer;
}

/* during a drag, every list that takes a drop shows its outline; the height stays, so nothing moves */
.is-dragging :deep(.meal-list) {
  outline: 2px dashed rgba(var(--v-theme-primary), 0.3);
  outline-offset: -2px;
  border-radius: 4px;
}
</style>
