import { format } from "date-fns";
import { describe, expect, test } from "vitest";
import {
  getLayout,
  getLoadRange,
  getMonthWeeks,
  isWholeWeeks,
  selectDay,
  selectDays,
  selectWeeks,
  stepSelection,
  viewAt,
} from "../use-mealplan-range-calendar";

const d = (value: string) => new Date(`${value}T12:00:00`);
const ymd = (date: Date) => format(date, "yyyy-MM-dd");
const range = (start: string, end: string) => ({ start: d(start), end: d(end) });
const asText = ({ range, view }: { range: { start: Date; end: Date }; view: string }) =>
  `${ymd(range.start)}..${ymd(range.end)} ${view}`;

describe("getMonthWeeks", () => {
  test("lays out November 2026 from Monday with ISO week numbers", () => {
    const weeks = getMonthWeeks(d("2026-11-15"), 1);
    expect(weeks.map(week => week.number)).toEqual([44, 45, 46, 47, 48, 49]);
    expect(ymd(weeks[0]!.days[0]!)).toBe("2026-10-26");
    expect(ymd(weeks.at(-1)!.days[6]!)).toBe("2026-12-06");
  });

  test("starts each row on Sunday when the household week starts on Sunday", () => {
    const weeks = getMonthWeeks(d("2026-02-10"), 0);
    expect(weeks.map(week => format(week.start, "EEE"))).toEqual(Array(weeks.length).fill("Sun"));
    expect(ymd(weeks[0]!.start)).toBe("2026-02-01");
    expect(weeks).toHaveLength(4);
  });
});

describe("views", () => {
  test("a week view starts on the household's first day of the week", () => {
    expect(asText(viewAt("week", d("2026-12-09"), 0))).toBe("2026-12-06..2026-12-12 week");
    expect(asText(viewAt("week", d("2026-12-09"), 1))).toBe("2026-12-07..2026-12-13 week");
  });

  test("a month view covers the month and loads its whole weeks", () => {
    const month = viewAt("month", d("2026-12-09"), 1);
    expect(asText(month)).toBe("2026-12-01..2026-12-31 month");
    expect(getLayout(month)).toBe("grid");
    const load = getLoadRange(month, 1);
    expect(`${ymd(load.start)}..${ymd(load.end)}`).toBe("2026-11-30..2027-01-03");
  });

  test("a range of days is laid out in columns up to a week and as a grid after that", () => {
    expect(getLayout({ view: "days", range: range("2026-12-07", "2026-12-10") })).toBe("columns");
    expect(getLayout({ view: "days", range: range("2026-12-07", "2026-12-20") })).toBe("grid");
  });

  test("the arrows move by the size of the view", () => {
    expect(asText(stepSelection(viewAt("day", d("2026-12-31"), 1), 1, 1))).toBe("2027-01-01..2027-01-01 day");
    expect(asText(stepSelection(viewAt("month", d("2026-01-31"), 1), 1, 1))).toBe("2026-02-01..2026-02-28 month");
    expect(asText(stepSelection({ view: "days", range: range("2026-12-07", "2026-12-09") }, -1, 1)))
      .toBe("2026-12-04..2026-12-06 days");
  });
});

describe("selection", () => {
  test("a day click moves a week view to the week of the day", () => {
    expect(asText(selectDay(d("2026-11-26"), viewAt("week", d("2026-12-07"), 1), 1)))
      .toBe("2026-11-23..2026-11-29 week");
  });

  test("a day click moves a month view to the month of the day", () => {
    expect(asText(selectDay(d("2026-11-26"), viewAt("month", d("2026-12-07"), 1), 1)))
      .toBe("2026-11-01..2026-11-30 month");
  });

  test("a day click keeps the length of a range of days", () => {
    expect(asText(selectDay(d("2026-11-26"), { view: "days", range: range("2026-12-07", "2026-12-09") }, 1)))
      .toBe("2026-11-26..2026-11-28 days");
  });

  test("a drag over part of a week selects a range of days", () => {
    expect(asText(selectDays(d("2026-11-27"), d("2026-11-24"), 1))).toBe("2026-11-24..2026-11-27 days");
  });

  test("a drag over one whole week selects the week view", () => {
    expect(asText(selectDays(d("2026-11-23"), d("2026-11-29"), 1))).toBe("2026-11-23..2026-11-29 week");
  });

  test("one week number selects the week view, several select a range", () => {
    expect(asText(selectWeeks(d("2026-12-09"), d("2026-12-09"), 0))).toBe("2026-12-06..2026-12-12 week");
    expect(asText(selectWeeks(d("2026-12-09"), d("2026-11-25"), 0))).toBe("2026-11-22..2026-12-12 days");
  });

  test("isWholeWeeks follows the first day of the week", () => {
    expect(isWholeWeeks(range("2026-11-23", "2026-11-29"), 1)).toBe(true);
    expect(isWholeWeeks(range("2026-11-23", "2026-11-29"), 0)).toBe(false);
  });
});
