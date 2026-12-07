import {
  addDays,
  addMonths,
  addWeeks,
  differenceInCalendarDays,
  endOfMonth,
  getWeek,
  isAfter,
  isSameDay,
  startOfDay,
  startOfMonth,
  startOfWeek,
  type Day,
} from "date-fns";
import type { DateRange } from "~/composables/use-group-mealplan";

/** The planner views. "days" is a range picked on the calendar that is not one day, one week or one month. */
export type PlannerView = "day" | "week" | "month" | "days";

/** How the planner lays out a view: one day in detail, days side by side, or a month grid. */
export type PlannerLayout = "day" | "columns" | "grid";

export interface PlannerSelection {
  view: PlannerView;
  /** The days of the view; for a month, the first and last day of the month */
  range: DateRange;
}

export interface CalendarWeek {
  start: Date;
  number: number;
  days: Date[];
}

function weekOptions(firstDayOfWeek: number) {
  const weekStartsOn = firstDayOfWeek as Day;
  // Weeks that start on Monday follow ISO 8601 numbering; other weeks count from the week of 1 January
  return { weekStartsOn, firstWeekContainsDate: weekStartsOn === 1 ? 4 as const : 1 as const };
}

/** The weeks from the week of `from` to the week of `to`, each with its seven days. */
export function getWeeks(from: Date, to: Date, firstDayOfWeek: number): CalendarWeek[] {
  const options = weekOptions(firstDayOfWeek);
  const weeks: CalendarWeek[] = [];
  for (let start = startOfWeek(from, options); !isAfter(start, to); start = addWeeks(start, 1)) {
    weeks.push({
      start,
      number: getWeek(start, options),
      days: Array.from({ length: 7 }, (_, i) => addDays(start, i)),
    });
  }
  return weeks;
}

/** The weeks shown for `month`: every week that has a day in the month, six rows at most. */
export function getMonthWeeks(month: Date, firstDayOfWeek: number): CalendarWeek[] {
  return getWeeks(startOfMonth(month), endOfMonth(month), firstDayOfWeek);
}

/** The two dates in order, as a range of whole days. */
export function orderedRange(a: Date, b: Date): DateRange {
  const [start, end] = a.getTime() <= b.getTime() ? [a, b] : [b, a];
  return { start: startOfDay(start), end: startOfDay(end) };
}

export function isWholeWeeks(range: DateRange, firstDayOfWeek: number): boolean {
  const weekStartsOn = firstDayOfWeek as Day;
  return isSameDay(range.start, startOfWeek(range.start, { weekStartsOn }))
    && isSameDay(addDays(range.end, 1), startOfWeek(addDays(range.end, 1), { weekStartsOn }));
}

export function isInRange(date: Date, range: DateRange): boolean {
  const day = startOfDay(date).getTime();
  return day >= startOfDay(range.start).getTime() && day <= startOfDay(range.end).getTime();
}

export function rangeLength(range: DateRange): number {
  return differenceInCalendarDays(range.end, range.start) + 1;
}

/** The day, week or month view that contains `date`. */
export function viewAt(view: Exclude<PlannerView, "days">, date: Date, firstDayOfWeek: number): PlannerSelection {
  const day = startOfDay(date);
  if (view === "day") {
    return { view, range: { start: day, end: day } };
  }
  if (view === "week") {
    const start = startOfWeek(day, { weekStartsOn: firstDayOfWeek as Day });
    return { view, range: { start, end: addDays(start, 6) } };
  }
  return { view, range: { start: startOfMonth(day), end: startOfDay(endOfMonth(day)) } };
}

/** A range of days as the view that fits it best: one day, one whole week, or a range of days. */
export function selectionFor(range: DateRange, firstDayOfWeek: number): PlannerSelection {
  const length = rangeLength(range);
  if (length === 1) return viewAt("day", range.start, firstDayOfWeek);
  if (length === 7 && isWholeWeeks(range, firstDayOfWeek)) return viewAt("week", range.start, firstDayOfWeek);
  return { view: "days", range };
}

export function getLayout(selection: PlannerSelection): PlannerLayout {
  switch (selection.view) {
    case "day":
      return "day";
    case "week":
      return "columns";
    case "month":
      return "grid";
    default:
      return rangeLength(selection.range) <= 7 ? "columns" : "grid";
  }
}

/** The weeks of a grid layout: the whole weeks of the month, or the weeks that a long range touches. */
export function getGridWeeks(selection: PlannerSelection, firstDayOfWeek: number): CalendarWeek[] {
  return getWeeks(selection.range.start, selection.range.end, firstDayOfWeek);
}

/** The days to load meals for: a grid also shows the days of the first and last week outside the range. */
export function getLoadRange(selection: PlannerSelection, firstDayOfWeek: number): DateRange {
  if (getLayout(selection) !== "grid") return selection.range;
  const weeks = getGridWeeks(selection, firstDayOfWeek);
  return { start: weeks[0]!.start, end: addDays(weeks.at(-1)!.start, 6) };
}

/** The previous (-1) or next (1) day, week, month, or range of the same length. */
export function stepSelection(selection: PlannerSelection, step: number, firstDayOfWeek: number): PlannerSelection {
  const { view, range } = selection;
  switch (view) {
    case "day":
      return viewAt(view, addDays(range.start, step), firstDayOfWeek);
    case "week":
      return viewAt(view, addWeeks(range.start, step), firstDayOfWeek);
    case "month":
      return viewAt(view, addMonths(range.start, step), firstDayOfWeek);
    default: {
      const length = rangeLength(range);
      return { view, range: { start: addDays(range.start, step * length), end: addDays(range.end, step * length) } };
    }
  }
}

/**
 * The planner after a click on one day in the calendar. Day, week and month views move to the day,
 * and a range of days keeps its length and starts on the day.
 */
export function selectDay(day: Date, current: PlannerSelection, firstDayOfWeek: number): PlannerSelection {
  if (current.view !== "days") return viewAt(current.view, day, firstDayOfWeek);
  const start = startOfDay(day);
  return { view: "days", range: { start, end: addDays(start, rangeLength(current.range) - 1) } };
}

/** The planner after a selection of several days (a drag or a shift-click). */
export function selectDays(from: Date, to: Date, firstDayOfWeek: number): PlannerSelection {
  return selectionFor(orderedRange(from, to), firstDayOfWeek);
}

/** The planner after a selection of whole weeks (a click or a drag on the week numbers). */
export function selectWeeks(from: Date, to: Date, firstDayOfWeek: number): PlannerSelection {
  const weekStartsOn = firstDayOfWeek as Day;
  const { start, end } = orderedRange(from, to);
  return selectionFor(
    { start: startOfWeek(start, { weekStartsOn }), end: addDays(startOfWeek(end, { weekStartsOn }), 6) },
    firstDayOfWeek,
  );
}
