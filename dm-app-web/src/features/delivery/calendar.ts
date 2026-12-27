/* Small date helpers for the delivery calendar (local calendar dates "YYYY-MM-DD"). */
import { locale } from "@/lib/format";

const pad = (n: number) => String(n).padStart(2, "0");
export const todayIso = (now = new Date()) => `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
export const monthOf = (date: string) => date.slice(0, 7);

export function addMonths(month: string, delta: number): string {
  const [y, m] = month.split("-").map(Number);
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}`;
}

/** Leading blank cells before day 1 (week starts on Sunday, like the prototype). */
export const firstWeekday = (month: string) => {
  const [y, m] = month.split("-").map(Number);
  return new Date(y, m - 1, 1).getDay();
};

export const parseLocal = (date: string) => new Date(`${date}T00:00:00`);

export function monthLabel(month: string, lang = "en") {
  const [y, m] = month.split("-").map(Number);
  return new Date(y, m - 1, 1).toLocaleDateString(locale(lang), { month: "long", year: "numeric" });
}

export function dayLabel(date: string, lang = "en", long = false) {
  return parseLocal(date).toLocaleDateString(locale(lang), long ? { weekday: "long", day: "numeric", month: "long" } : { weekday: "short", day: "numeric", month: "short" });
}

export const WEEKDAYS_SHORT = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
