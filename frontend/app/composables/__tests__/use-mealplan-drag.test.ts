import type { SortableEvent } from "sortablejs";
import { describe, expect, test, vi } from "vitest";
import { copyMeal, getReorderedDays, planKey, useMealPlanDrag } from "../use-mealplan-drag";
import type { MealsByDate } from "~/composables/use-group-mealplan";
import type { PlanEntryOut } from "~/lib/api/types/meal-plan";

const meal = (id: number) => ({ id }) as PlanEntryOut;
const week: MealsByDate = { date: new Date(2026, 11, 7), endDate: new Date(2026, 11, 13), meals: [] };
const monday: MealsByDate = { date: new Date(2026, 11, 7), meals: [] };
const tuesday: MealsByDate = { date: new Date(2026, 11, 8), meals: [] };
const plans = [week, monday, tuesday];

describe("planKey", () => {
  test("keeps a week apart from the day it starts on", () => {
    expect(planKey(week)).not.toBe(planKey(monday));
  });
});

describe("getReorderedDays", () => {
  test("saves both days when a meal moves to another day", () => {
    const lists = {
      [planKey(monday)]: [meal(1)],
      [planKey(tuesday)]: [meal(3), meal(2)],
    };
    expect(getReorderedDays(plans, lists, 1, 2)).toEqual([
      { date: "2026-12-07", endDate: null, entryIds: [1] },
      { date: "2026-12-08", endDate: null, entryIds: [3, 2] },
    ]);
  });

  test("saves one day when meals change order on the same day", () => {
    const lists = { [planKey(monday)]: [meal(2), meal(1)] };
    expect(getReorderedDays(plans, lists, 1, 1)).toEqual([
      { date: "2026-12-07", endDate: null, entryIds: [2, 1] },
    ]);
  });

  test("gives a week its end date and an emptied day no meals", () => {
    const lists = { [planKey(week)]: [meal(1)], [planKey(monday)]: [] };
    expect(getReorderedDays(plans, lists, 1, 0)).toEqual([
      { date: "2026-12-07", endDate: null, entryIds: [] },
      { date: "2026-12-07", endDate: "2026-12-13", entryIds: [1] },
    ]);
  });
});

describe("useMealPlanDrag", () => {
  test("saves a meal dragged off a day that is over as a copy at its drop position", async () => {
    const original = { id: 5, date: "2026-12-07", endDate: null, entryType: "dinner" } as PlanEntryOut;
    const days: MealsByDate[] = [
      { date: new Date(2026, 11, 7), meals: [original] },
      { date: new Date(2026, 11, 8), meals: [meal(3)] },
    ];
    const copy = vi.fn();
    const reorder = vi.fn();
    const actions = { copy, reorder } as unknown as Parameters<typeof useMealPlanDrag>[1];
    const { lists, onEnd } = useMealPlanDrag(() => days, actions);

    // What the drag library leaves behind for a copy: the source list as it was, a copy in the target list
    lists[planKey(days[1]!)] = [copyMeal(original), meal(3)];
    await onEnd({
      from: { dataset: { index: "0" } },
      to: { dataset: { index: "1" } },
      item: { dataset: { mealId: "5" } },
      pullMode: "clone",
      oldIndex: 0,
      newIndex: 0,
    } as unknown as SortableEvent);

    expect(reorder).not.toHaveBeenCalled();
    expect(lists[planKey(days[0]!)]!.map(m => m.id)).toEqual([5]);
    expect(copy).toHaveBeenCalledWith(
      expect.objectContaining({ id: -5, date: "2026-12-08", entryType: "dinner" }),
      { date: "2026-12-08", endDate: null, entryIds: [-5, 3] },
    );
  });
});
