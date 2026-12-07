<template>
  <div class="month" :class="{ 'month--compact': compact }">
    <div class="month-row month-header" aria-hidden="true">
      <div v-for="(name, i) in weekdayNames" :key="i" class="weekday text-caption">
        {{ name }}
      </div>
    </div>

    <div v-for="week in weeks" :key="week.start.getTime()" class="month-week">
      <div
        v-for="band in bandsFor(week.start)"
        :key="planKey(band)"
        class="week-band"
        :class="{ 'is-past': isPast(band) }"
        @click="onClick($event, band.date, band.endDate)"
      >
        <span class="week-band-label text-caption">{{ $t("meal-plan.whole-week") }}</span>
        <MealPlanMealList :plan="band" :density="compact ? 'thumb' : 'line'" :past="isPast(band)" row :disabled="compact" />
      </div>

      <div class="month-row">
        <div
          v-for="day in week.days"
          :key="day.getTime()"
          class="month-cell"
          :class="cellClasses(day)"
          @click="onClick($event, day)"
        >
          <div class="month-cell-header">
            <button
              type="button"
              class="day-number"
              :aria-label="$d(day, 'medium')"
              :aria-current="isToday(day) ? 'date' : undefined"
              @click.stop="calendar.openDay(day)"
            >
              {{ day.getDate() }}
            </button>
          </div>
          <MealPlanMealList
            v-if="plan(day)"
            :plan="plan(day)!"
            :density="compact ? 'thumb' : 'line'"
            :past="isPast(plan(day)!)"
            :limit="compact ? 4 : 3"
            :row="compact"
            :disabled="compact"
          />
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { format, isToday } from "date-fns";
import MealPlanMealList from "~/components/Domain/Mealplan/MealPlanMealList.vue";
import type { DateRange, MealsByDate } from "~/composables/use-group-mealplan";
import { isFreeSpaceClick, isPast, useMealPlanCalendar, weekPlansFor } from "~/composables/use-mealplan-calendar";
import { planKey } from "~/composables/use-mealplan-drag";
import type { CalendarWeek } from "~/composables/use-mealplan-range-calendar";
import { isInRange } from "~/composables/use-mealplan-range-calendar";

const props = defineProps<{
  weeks: CalendarWeek[];
  days: Map<string, MealsByDate>;
  weeksWithMeals: MealsByDate[];
  /** Days outside the range (the ends of the first and last week of a month) are dimmed */
  range: DateRange;
  /** A phone: meals show as images only, and a tap on a day opens it */
  compact?: boolean;
}>();

const calendar = useMealPlanCalendar();
const i18n = useI18n();

const weekdayNames = computed(() => {
  const formatter = new Intl.DateTimeFormat(i18n.locale.value, { weekday: props.compact ? "narrow" : "short" });
  return props.weeks[0]?.days.map(day => formatter.format(day)) ?? [];
});

function plan(day: Date) {
  return props.days.get(format(day, "yyyy-MM-dd"));
}

/** Meals planned for a whole week show in a band over the week, only when there are some */
function bandsFor(weekStart: Date) {
  return weekPlansFor(props.weeksWithMeals, weekStart).filter(week => week.meals.length);
}

/** On a phone a tap opens the day; on a larger screen a click on the free space of a day adds a meal */
function onClick(event: MouseEvent, date: Date, endDate: Date | null = null) {
  if (props.compact) {
    calendar.openDay(date);
  }
  else if (isFreeSpaceClick(event)) {
    calendar.addMeal(date, endDate);
  }
}

function cellClasses(day: Date) {
  return {
    "is-outside": !isInRange(day, props.range),
    "is-past": isPast({ date: day }),
    "is-today": isToday(day),
  };
}
</script>

<style scoped>
.month {
  border: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
  border-radius: 8px;
  overflow: hidden;
}

.month-row {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
}

.month-header {
  border-bottom: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
}

.weekday {
  padding: 0.375rem 0.5rem;
  font-size: 0.75rem;
  text-transform: uppercase;
  letter-spacing: 0.04em;
  color: rgba(var(--v-theme-on-surface), var(--v-medium-emphasis-opacity));
}

.month-week + .month-week {
  border-top: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
}

.month-cell,
.week-band {
  cursor: pointer;
}

.month-cell:hover,
.week-band:hover {
  background-color: rgba(var(--v-theme-primary), 0.04);
}

.month-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
  min-height: 7.5rem;
  padding: 0.25rem;
}

.month-cell + .month-cell {
  border-inline-start: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
}

.month-cell-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 1.75rem;
}

.day-number {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 1.75rem;
  height: 1.75rem;
  padding: 0 0.25rem;
  border: 0;
  border-radius: 999px;
  background: none;
  color: inherit;
  font: inherit;
  font-size: 0.875rem;
  cursor: pointer;
}

.day-number:hover,
.day-number:focus-visible {
  background-color: rgba(var(--v-theme-on-surface), 0.08);
}

.is-today .day-number {
  background-color: rgb(var(--v-theme-primary));
  color: rgb(var(--v-theme-on-primary));
  font-weight: 600;
}

/* days that are over get a gray background; their meals turn gray in MealPlanEntry */
.month-cell.is-past {
  background-color: rgba(var(--v-theme-on-surface), 0.03);
}

.month-cell.is-past .day-number {
  color: rgba(var(--v-theme-on-surface), var(--v-medium-emphasis-opacity));
}

.month-cell.is-outside .day-number {
  color: rgba(var(--v-theme-on-surface), var(--v-disabled-opacity));
}

.week-band {
  display: flex;
  align-items: center;
  gap: 0.5rem;
  padding: 0.125rem 0.375rem 0.125rem 0.625rem;
  border-bottom: 1px solid rgba(var(--v-border-color), var(--v-border-opacity));
  background-color: rgba(var(--v-theme-primary), 0.05);
}

.week-band.is-past {
  background-color: rgba(var(--v-theme-on-surface), 0.03);
}

.week-band-label {
  flex-shrink: 0;
  color: rgba(var(--v-theme-on-surface), var(--v-medium-emphasis-opacity));
}

/* on a phone a month cell is too small for its own controls: a tap anywhere opens the day */
.month--compact .month-cell {
  min-height: 4.5rem;
  padding: 2px;
  cursor: pointer;
}

.month--compact .month-cell-header {
  justify-content: center;
}

.month--compact .weekday {
  text-align: center;
  padding-inline: 0;
}

.month--compact :deep(.meal) {
  pointer-events: none;
}

.month--compact :deep(.meal-list--row) {
  justify-content: center;
}
</style>
