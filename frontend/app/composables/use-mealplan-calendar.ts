import { addDays, format, isBefore, isSameDay, parseISO, startOfDay, startOfToday } from "date-fns";
import type { InjectionKey } from "vue";
import type { SortableEvent } from "sortablejs";
import type { MealsByDate, useMealplans, DateRange } from "~/composables/use-group-mealplan";
import { getWeekRange } from "~/composables/use-group-mealplan";
import type { PlanEntryOut } from "~/lib/api/types/meal-plan";

/** How much of a meal the planner shows: an image only, a line, a tile with a larger image, or the full card. */
export type MealDensity = "thumb" | "line" | "tile" | "card";

export interface PlannerDays {
  /** Every day of the range, with its meals */
  days: MealsByDate[];
  /** Every week the range touches, with the meals planned for the whole week */
  weeks: MealsByDate[];
}

/**
 * The meals of `range` by day, and the meals planned for a whole week by week. Week entries are grouped
 * by their own dates rather than the current weeks, so they still show up if the household's first day
 * of the week has changed since they were planned.
 */
export function groupMeals(meals: PlanEntryOut[], range: DateRange, firstDayOfWeek: number): PlannerDays {
  const days: MealsByDate[] = [];
  for (let day = startOfDay(range.start); !isBefore(range.end, day); day = addDays(day, 1)) {
    days.push({ date: day, meals: meals.filter(meal => !meal.endDate && isSameDay(parseISO(meal.date), day)) });
  }

  const weeks = new Map<string, MealsByDate>();
  const weekFor = (start: Date, end: Date) => {
    const key = format(start, "yyyy-MM-dd");
    if (!weeks.has(key)) weeks.set(key, { date: start, endDate: end, meals: [] });
    return weeks.get(key)!;
  };
  for (const day of days) {
    const { start, end } = getWeekRange(day.date, firstDayOfWeek);
    weekFor(start, end);
  }
  for (const meal of meals) {
    if (meal.endDate) weekFor(parseISO(meal.date), parseISO(meal.endDate)).meals.push(meal);
  }

  return { days, weeks: [...weeks.values()].sort((a, b) => a.date.getTime() - b.date.getTime()) };
}

/** A day (or a week) that is over: it ended before today. */
export function isPast(plan: Pick<MealsByDate, "date" | "endDate">): boolean {
  return isBefore(plan.endDate ?? plan.date, startOfToday());
}

/** The week entries that start in the week of `weekStart`. */
export function weekPlansFor(weeks: MealsByDate[], weekStart: Date): MealsByDate[] {
  const end = addDays(weekStart, 7);
  return weeks.filter(week => !isBefore(week.date, weekStart) && isBefore(week.date, end));
}

/** What the planner layouts share with the day cells and meals inside them. */
export interface MealPlanCalendarContext {
  actions: ReturnType<typeof useMealplans>["actions"];
  lists: Record<string, PlanEntryOut[]>;
  dragging: Ref<boolean>;
  onStart: () => void;
  onEnd: (evt: SortableEvent) => void;
  /** The position of a day or week in the plans that drags are saved against */
  indexOf: (plan: MealsByDate) => number;
  /** Touch screens drag after a long press, so a tap still opens a meal and a swipe still scrolls */
  coarsePointer: Ref<boolean>;
  editMeal: (meal: PlanEntryOut) => void;
  /** Opens the recipe search to add meals on a day, or for the whole week when `endDate` is set */
  addMeal: (date: Date, endDate?: Date | null) => void;
  openDay: (date: Date) => void;
}

/**
 * A click on the free space of a day adds a meal; a click on a meal, a button, or a link does its own thing.
 */
export function isFreeSpaceClick(event: MouseEvent): boolean {
  const target = event.target as HTMLElement | null;
  return !target?.closest("button, a, input, .v-btn, .v-chip, .meal-list-item");
}

export const MEAL_PLAN_CALENDAR: InjectionKey<MealPlanCalendarContext> = Symbol("meal-plan-calendar");

export function useMealPlanCalendar(): MealPlanCalendarContext {
  const context = inject(MEAL_PLAN_CALENDAR);
  if (!context) throw new Error("useMealPlanCalendar() needs a planner view around it");
  return context;
}
