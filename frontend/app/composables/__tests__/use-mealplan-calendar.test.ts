import { addDays, format, startOfToday } from "date-fns";
import { describe, expect, test } from "vitest";
import { groupMeals, isPast, weekPlansFor } from "../use-mealplan-calendar";
import type { PlanEntryOut } from "~/lib/api/types/meal-plan";

const d = (value: string) => new Date(`${value}T00:00:00`);
const meal = (id: number, date: string, endDate: string | null = null) =>
  ({ id, date, endDate, entryType: "dinner" }) as PlanEntryOut;

describe("groupMeals", () => {
  const meals = [
    meal(1, "2026-12-08"),
    meal(2, "2026-12-08"),
    meal(3, "2026-12-10"),
    meal(4, "2026-12-07", "2026-12-13"),
  ];

  test("puts each meal on its day and each week entry on its week", () => {
    const { days, weeks } = groupMeals(meals, { start: d("2026-12-07"), end: d("2026-12-13") }, 1);
    expect(days).toHaveLength(7);
    expect(days.map(day => day.meals.map(m => m.id))).toEqual([[], [1, 2], [], [3], [], [], []]);
    expect(weeks.map(week => [format(week.date, "yyyy-MM-dd"), week.meals.map(m => m.id)])).toEqual([["2026-12-07", [4]]]);
  });

  test("keeps a week entry planned with another first day of the week apart", () => {
    const { weeks } = groupMeals(meals, { start: d("2026-12-06"), end: d("2026-12-12") }, 0);
    expect(weeks.map(week => format(week.date, "yyyy-MM-dd"))).toEqual(["2026-12-06", "2026-12-07"]);
    expect(weekPlansFor(weeks, d("2026-12-06")).map(week => week.meals.length)).toEqual([0, 1]);
  });
});

describe("isPast", () => {
  test("a day is past from the day after; a week only after its last day", () => {
    const today = startOfToday();
    expect(isPast({ date: addDays(today, -1) })).toBe(true);
    expect(isPast({ date: today })).toBe(false);
    expect(isPast({ date: addDays(today, -6), endDate: today })).toBe(false);
  });
});
