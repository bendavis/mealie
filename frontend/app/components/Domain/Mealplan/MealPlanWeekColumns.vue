<template>
  <div>
    <div
      v-for="week in weeksWithMeals"
      :key="planKey(week)"
      class="week-band mb-2"
      :class="{ 'is-past': isPast(week) }"
    >
      <div class="week-band-label">
        <span class="text-subtitle-2">{{ $t("meal-plan.whole-week") }}</span>
        <span class="text-caption text-medium-emphasis">{{ $d(week.date, "short") }} - {{ $d(week.endDate!, "short") }}</span>
      </div>
      <MealPlanMealList :plan="week" density="line" :past="isPast(week)" row />
      <MealPlanDayActions :day="week.date" :end-date="week.endDate" :meals="week.meals" />
    </div>

    <!-- a phone stacks the days, each on one row; a larger screen puts them side by side -->
    <div v-if="agenda" class="agenda">
      <div
        v-for="day in days"
        :key="day.date.getTime()"
        class="agenda-day"
        :class="{ 'is-past': isPast(day), 'is-today': isToday(day.date) }"
      >
        <button type="button" class="agenda-date" @click="calendar.openDay(day.date)">
          <span class="text-caption">{{ weekdayFormat.format(day.date) }}</span>
          <span class="date-number">{{ day.date.getDate() }}</span>
        </button>
        <MealPlanMealList :plan="day" density="line" :past="isPast(day)" />
        <MealPlanDayActions :day="day.date" :meals="day.meals" />
      </div>
    </div>

    <div v-else class="columns" :style="{ '--columns': days.length }">
      <div
        v-for="day in days"
        :key="day.date.getTime()"
        class="column"
        :class="{ 'is-past': isPast(day), 'is-today': isToday(day.date) }"
      >
        <div class="column-header">
          <button type="button" class="column-date" @click="calendar.openDay(day.date)">
            <span class="text-caption">{{ weekdayFormat.format(day.date) }}</span>
            <span class="date-number">{{ day.date.getDate() }}</span>
          </button>
          <MealPlanDayActions :day="day.date" :meals="day.meals" />
        </div>
        <MealPlanMealList :plan="day" density="tile" :past="isPast(day)" />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { isToday } from "date-fns";
import MealPlanDayActions from "~/components/Domain/Mealplan/MealPlanDayActions.vue";
import MealPlanMealList from "~/components/Domain/Mealplan/MealPlanMealList.vue";
import type { MealsByDate } from "~/composables/use-group-mealplan";
import { isPast, useMealPlanCalendar } from "~/composables/use-mealplan-calendar";
import { planKey } from "~/composables/use-mealplan-drag";

defineProps<{
  days: MealsByDate[];
  /** The weeks the days are in, each with its meals planned for the whole week */
  weeksWithMeals: MealsByDate[];
  /** A phone: one row per day instead of one column */
  agenda?: boolean;
}>();

const calendar = useMealPlanCalendar();
const i18n = useI18n();
const weekdayFormat = computed(() => new Intl.DateTimeFormat(i18n.locale.value, { weekday: "short" }));
</script>

<style scoped>
.week-band {
  display: flex;
  align-items: center;
  gap: 0.75rem;
  padding: 0.375rem 0.5rem;
  border-radius: 8px;
  background-color: rgba(var(--v-theme-primary), 0.08);
}

.week-band.is-past {
  background-color: rgba(var(--v-theme-on-surface), 0.05);
}

.week-band-label {
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  line-height: 1.2;
}

.date-number {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 2rem;
  height: 2rem;
  border-radius: 999px;
  font-size: 1.25rem;
  font-weight: 500;
}

.is-today .date-number {
  background-color: rgb(var(--v-theme-primary));
  color: rgb(var(--v-theme-on-primary));
}

.is-past .date-number,
.is-past .text-caption {
  color: rgba(var(--v-theme-on-surface), var(--v-medium-emphasis-opacity));
}

/* columns: one per day, all the same width, like a calendar week */
.columns {
  display: grid;
  grid-template-columns: repeat(var(--columns), minmax(0, 1fr));
  border: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
  border-radius: 8px;
  overflow: hidden;
}

.column {
  display: flex;
  flex-direction: column;
  gap: 0.375rem;
  min-width: 0;
  min-height: 24rem;
  padding: 0.375rem;
}

.column + .column {
  border-inline-start: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
}

.column.is-past {
  background-color: rgba(var(--v-theme-on-surface), 0.04);
}

.column.is-today {
  background-color: rgba(var(--v-theme-primary), 0.05);
}

.column-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
}

.column-date,
.agenda-date {
  display: flex;
  flex-direction: column;
  align-items: center;
  border: 0;
  border-radius: 8px;
  background: none;
  color: inherit;
  font: inherit;
  cursor: pointer;
}

.column-date {
  align-items: flex-start;
  padding: 0.125rem 0.25rem;
}

.column-date:hover,
.agenda-date:hover,
.column-date:focus-visible,
.agenda-date:focus-visible {
  background-color: rgba(var(--v-theme-on-surface), 0.06);
}

/* agenda: a row per day with the date on the left */
.agenda {
  border: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
  border-radius: 8px;
  overflow: hidden;
}

.agenda-day {
  display: flex;
  align-items: flex-start;
  gap: 0.5rem;
  padding: 0.375rem 0.25rem 0.375rem 0;
}

.agenda-day + .agenda-day {
  border-top: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
}

.agenda-day.is-past {
  background-color: rgba(var(--v-theme-on-surface), 0.04);
}

.agenda-day.is-today {
  background-color: rgba(var(--v-theme-primary), 0.05);
}

.agenda-date {
  flex-shrink: 0;
  width: 3.5rem;
  padding: 0.125rem 0;
}

@media (max-width: 599.98px) {
  .week-band {
    flex-wrap: wrap;
  }
}
</style>
