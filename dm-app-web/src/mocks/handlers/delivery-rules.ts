/*
 * Pure delivery scheduling rules (ported from prototype/js/delivery.js and the calendar in views/checkout.js).
 * A 5-digit postcode resolves to a zone; the zone sets the weekdays served, lead time, fees and free-delivery
 * threshold. The calendar greys out past dates, dates inside the notice period (one more day after the
 * 2 pm cutoff), dates beyond the booking window, public holidays, store closures, non-delivery weekdays and
 * fully booked days. "Fully booked" is simulated deterministically (hash), plus real bookings vs capacity.
 * Dates are local calendar dates "YYYY-MM-DD" (the shop and its shoppers are in Malaysia).
 */

export interface RuleZone {
  id: string;
  name: string;
  days: number[]; // 0 = Sunday
  leadDays: number;
  fees: Record<string, number | null>;
  freeOver: number | null;
}

export interface RuleConfig {
  windowDays: number;
  orderCutoffHour: number;
  expressCutoffHour: number;
  holidays: Record<string, string>;
  closures: Record<string, string>;
  /** booked count per "zone|date|slot" */
  booked?: Record<string, number>;
  slotCapacity?: number;
}

export type DayState = "available" | "past" | "beyond" | "holiday" | "closed" | "full";
export interface DayStatus {
  state: DayState;
  reason: string;
}

const pad = (n: number) => String(n).padStart(2, "0");
export const isoDate = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
export const parseDate = (s: string) => new Date(`${s}T00:00:00`);
export function addDays(d: Date, n: number): Date {
  const x = new Date(d);
  x.setHours(0, 0, 0, 0);
  x.setDate(x.getDate() + n);
  return x;
}
const WEEKDAYS = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];
const hour12 = (h: number) => `${h % 12 || 12} ${h >= 12 ? "pm" : "am"}`;

/** Stable pseudo-random number from a string (simulates booked-out days and slots). */
export const hash = (s: string) => [...s].reduce((h, c) => (h * 31 + c.charCodeAt(0)) >>> 0, 7);

export function earliestDate(zone: RuleZone, cfg: RuleConfig, now: Date): Date {
  return addDays(now, zone.leadDays + (now.getHours() >= cfg.orderCutoffHour ? 1 : 0));
}

export function dayStatus(zone: RuleZone, cfg: RuleConfig, date: string, now: Date): DayStatus {
  const d = parseDate(date);
  if (d < addDays(now, 0)) return { state: "past", reason: "Past date" };
  if (d < earliestDate(zone, cfg, now))
    return { state: "past", reason: `Needs ${zone.leadDays} day${zone.leadDays > 1 ? "s" : ""} notice (order before ${hour12(cfg.orderCutoffHour)})` };
  if (d > addDays(now, cfg.windowDays)) return { state: "beyond", reason: `Bookable up to ${cfg.windowDays} days ahead` };
  if (cfg.holidays[date]) return { state: "holiday", reason: cfg.holidays[date] };
  if (cfg.closures[date]) return { state: "holiday", reason: cfg.closures[date] };
  if (!zone.days.includes(d.getDay())) return { state: "closed", reason: `No ${zone.name} deliveries on ${WEEKDAYS[d.getDay()]}` };
  if (hash(date + zone.id) % 7 === 3) return { state: "full", reason: "Fully booked" };
  return { state: "available", reason: "Available" };
}

export function slotStatus(zone: RuleZone, cfg: RuleConfig, date: string, slot: string): "available" | "full" {
  if (hash(`${date}|${slot}|${zone.id}`) % 5 === 0) return "full";
  const booked = cfg.booked?.[`${zone.id}|${date}|${slot}`] ?? 0;
  if (cfg.slotCapacity != null && booked >= cfg.slotCapacity) return "full";
  return "available";
}

/** Day state for a method with slots: a bookable day with every slot full counts as fully booked. */
export function dayStateWithSlots(zone: RuleZone, cfg: RuleConfig, date: string, slots: string[], now: Date): DayStatus {
  const st = dayStatus(zone, cfg, date, now);
  if (st.state === "available" && slots.length && slots.every((s) => slotStatus(zone, cfg, date, s) === "full"))
    return { state: "full", reason: "All slots fully booked" };
  return st;
}

export function nextAvailable(zone: RuleZone, cfg: RuleConfig, now: Date, slots: string[] = []): string | null {
  for (let i = 0; i <= cfg.windowDays; i++) {
    const s = isoDate(addDays(now, i));
    if (dayStateWithSlots(zone, cfg, s, slots, now).state === "available") return s;
  }
  return null;
}

export function expressStatus(zone: RuleZone | null, cfg: RuleConfig, now: Date): { ok: boolean; reason: string } {
  if (!zone) return { ok: false, reason: "Enter a delivery postcode" };
  if (zone.fees.express == null) return { ok: false, reason: `Not offered in ${zone.name}` };
  const today = isoDate(now);
  if (cfg.holidays[today] || cfg.closures[today]) return { ok: false, reason: "No express today (holiday)" };
  if (!zone.days.includes(now.getDay())) return { ok: false, reason: "No express in your area today" };
  if (now.getHours() >= cfg.expressCutoffHour) return { ok: false, reason: `Today's express cutoff (${hour12(cfg.expressCutoffHour)}) has passed` };
  return { ok: true, reason: "Arrives today, within 4 hours" };
}

/** Every day of a month ("2026-11") with its state for the method's slots. */
export function calendarMonth(zone: RuleZone, cfg: RuleConfig, month: string, slots: string[], now: Date) {
  const [y, m] = month.split("-").map(Number);
  const days = new Date(y, m, 0).getDate();
  const out: { date: string; state: DayState; reason: string }[] = [];
  for (let d = 1; d <= days; d++) {
    const date = `${y}-${pad(m)}-${pad(d)}`;
    out.push({ date, ...dayStateWithSlots(zone, cfg, date, slots, now) });
  }
  return out;
}

/** Pickup dates: the next N days from tomorrow (prototype pickupBlock()). */
export function pickupDates(_cfg: RuleConfig, now: Date, n = 7): string[] {
  const out: string[] = [];
  for (let i = 1; i <= n; i++) out.push(isoDate(addDays(now, i)));
  return out;
}

export const isValidPostcode = (s: string | null | undefined) => /^\d{5}$/.test(String(s ?? "").trim());
