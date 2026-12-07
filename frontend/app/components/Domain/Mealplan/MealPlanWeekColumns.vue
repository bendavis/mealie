<template>
  <!-- a phone stacks the days, each on one row; a larger screen puts them side by side -->
  <div v-if="agenda" class="frame">
    <div
      v-for="week in weeksWithMeals"
      :key="planKey(week)"
      class="week-row addable"
      :class="{ 'is-past': isPast(week) }"
      @click="addOnFreeSpace($event, week.date, week.endDate)"
    >
      <span class="week-label text-caption">{{ weekLabel(week) }}</span>
      <MealPlanMealList :plan="week" density="line" :past="isPast(week)" row />
      <span v-if="!week.meals.length" class="add-hint">{{ $t("meal-plan.add-a-meal") }}</span>
    </div>
    <div
      v-for="day in days"
      :key="day.date.getTime()"
      class="agenda-day addable"
      :class="dayClasses(day)"
      @click="addOnFreeSpace($event, day.date)"
    >
      <button type="button" class="date-button agenda-date" @click="calendar.openDay(day.date)">
        <span class="weekday">{{ weekdayFormat.format(day.date) }}</span>
        <span class="date-number">{{ day.date.getDate() }}</span>
      </button>
      <div class="agenda-meals">
        <MealPlanMealList :plan="day" density="line" :past="isPast(day)" />
        <span v-if="!day.meals.length" class="add-hint">{{ $t("meal-plan.add-a-meal") }}</span>
      </div>
    </div>
  </div>

  <div v-else class="frame columns" :style="{ '--columns': days.length }">
    <div
      v-for="day in days"
      :key="`header-${day.date.getTime()}`"
      class="cell column-header"
      :class="dayClasses(day)"
    >
      <button type="button" class="date-button" @click="calendar.openDay(day.date)">
        <span class="weekday">{{ weekdayFormat.format(day.date) }}</span>
        <span class="date-number">{{ day.date.getDate() }}</span>
      </button>
    </div>

    <!-- meals for the whole week, in one row across the days, like all-day events -->
    <div
      v-for="week in weeksWithMeals"
      :key="planKey(week)"
      class="week-row addable"
      :class="{ 'is-past': isPast(week) }"
      @click="addOnFreeSpace($event, week.date, week.endDate)"
    >
      <span class="week-label text-caption">{{ weekLabel(week) }}</span>
      <MealPlanMealList :plan="week" density="line" :past="isPast(week)" row />
      <span v-if="!week.meals.length" class="add-hint">{{ $t("meal-plan.add-a-meal") }}</span>
    </div>

    <div
      v-for="day in days"
      :key="`body-${day.date.getTime()}`"
      class="cell column-body addable"
      :class="dayClasses(day)"
      @click="addOnFreeSpace($event, day.date)"
    >
      <MealPlanMealList :plan="day" density="tile" :past="isPast(day)" />
      <span v-if="!day.meals.length" class="add-hint">{{ $t("meal-plan.add-a-meal") }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { isSameDay, isToday } from "date-fns";
import MealPlanMealList from "~/components/Domain/Mealplan/MealPlanMealList.vue";
import type { MealsByDate } from "~/composables/use-group-mealplan";
import { isFreeSpaceClick, isPast, useMealPlanCalendar } from "~/composables/use-mealplan-calendar";
import { planKey } from "~/composables/use-mealplan-drag";

const props = defineProps<{
  days: MealsByDate[];
  /** The weeks the days are in, each with its meals planned for the whole week */
  weeksWithMeals: MealsByDate[];
  /** A phone: one row per day instead of one column */
  agenda?: boolean;
}>();

const calendar = useMealPlanCalendar();
const i18n = useI18n();
const weekdayFormat = computed(() => new Intl.DateTimeFormat(i18n.locale.value, { weekday: "short" }));

/** "Whole week", with the dates only when the week is not exactly the days shown */
function weekLabel(week: MealsByDate) {
  const first = props.days[0]?.date;
  const last = props.days.at(-1)?.date;
  const matches = props.weeksWithMeals.length === 1 && first && last && week.endDate
    && isSameDay(week.date, first) && isSameDay(week.endDate, last);
  const label = i18n.t("meal-plan.whole-week");
  return matches ? label : `${label} · ${i18n.d(week.date, "short")} - ${i18n.d(week.endDate!, "short")}`;
}

/** A click on the free space of a day or a week opens the recipe search for it */
function addOnFreeSpace(event: MouseEvent, date: Date, endDate: Date | null = null) {
  if (isFreeSpaceClick(event)) calendar.addMeal(date, endDate);
}

function dayClasses(day: MealsByDate) {
  return { "is-past": isPast(day), "is-today": isToday(day.date) };
}
</script>

<style scoped>
.frame {
  border: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
  border-radius: 8px;
  overflow: hidden;
}

.columns {
  display: grid;
  grid-template-columns: repeat(var(--columns), minmax(0, 1fr));
}

.cell {
  min-width: 0;
  padding: 0.375rem;
}

/* a line between the days */
.column-header + .column-header,
.column-body + .column-body {
  border-inline-start: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
}

.column-header {
  display: flex;
  align-items: flex-start;
  border-bottom: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
}

.column-body {
  display: flex;
  flex-direction: column;
  min-height: 24rem;
}

.is-past {
  background-color: rgba(var(--v-theme-on-surface), 0.03);
}

.date-button {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  padding: 0.125rem 0.25rem;
  border: 0;
  border-radius: 8px;
  background: none;
  color: inherit;
  font: inherit;
  cursor: pointer;
}

.date-button:hover,
.date-button:focus-visible {
  background-color: rgba(var(--v-theme-on-surface), 0.06);
}

.weekday {
  font-size: 0.75rem;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  color: rgba(var(--v-theme-on-surface), var(--v-medium-emphasis-opacity));
}

.date-number {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 2rem;
  height: 2rem;
  margin-inline-start: -0.25rem;
  border-radius: 999px;
  font-size: 1.25rem;
}

.is-today .weekday {
  color: rgb(var(--v-theme-primary));
  font-weight: 600;
}

.is-today .date-number {
  background-color: rgb(var(--v-theme-primary));
  color: rgb(var(--v-theme-on-primary));
}

.is-past .date-number {
  color: rgba(var(--v-theme-on-surface), var(--v-medium-emphasis-opacity));
}

.week-row {
  grid-column: 1 / -1;
  display: flex;
  align-items: center;
  gap: 0.5rem;
  min-height: 2.5rem;
  padding: 0.25rem 0.375rem 0.25rem 0.625rem;
  border-bottom: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
  background-color: rgba(var(--v-theme-primary), 0.05);
}

.week-row.is-past {
  background-color: rgba(var(--v-theme-on-surface), 0.03);
}

.week-label {
  flex-shrink: 0;
  color: rgba(var(--v-theme-on-surface), var(--v-medium-emphasis-opacity));
}

/* the free space of a day adds a meal */
.addable {
  cursor: pointer;
}

.addable:hover {
  background-color: rgba(var(--v-theme-primary), 0.04);
}

.add-hint {
  padding: 0.25rem;
  font-size: 0.8125rem;
  color: rgba(var(--v-theme-on-surface), var(--v-disabled-opacity));
}

.column-body .add-hint {
  position: absolute;
  inset-inline: 0;
  top: 0.75rem;
  text-align: center;
  pointer-events: none;
}

.column-body {
  position: relative;
}

.agenda-meals {
  position: relative;
  display: flex;
  flex-direction: column;
  flex-grow: 1;
  min-width: 0;
}

.agenda-meals .add-hint {
  position: absolute;
  top: 0.25rem;
  pointer-events: none;
}

.week-row .add-hint {
  position: absolute;
  inset-inline-start: 7rem;
  pointer-events: none;
}

.week-row {
  position: relative;
}

/* agenda: a row per day with the date on the left */
.agenda-day {
  display: flex;
  align-items: flex-start;
  gap: 0.5rem;
  min-height: 3.75rem;
  padding: 0.375rem 0.25rem 0.375rem 0;
}

.agenda-day + .agenda-day {
  border-top: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
}

.agenda-date {
  flex-shrink: 0;
  align-items: center;
  width: 3.5rem;
}

.agenda-date .date-number {
  margin-inline-start: 0;
}

@media (max-width: 599.98px) {
  .week-row {
    flex-wrap: wrap;
  }
}
</style>
