/* Mock handlers: delivery.locations/setLocation/quote/calendar/slots/pickupStores. Rules: ./delivery-rules.ts */
import type { RequestHandler } from "msw";
import type { DeliveryMethod } from "@/api/types";
import { defineSlice, persist } from "../db";
import { body, cartKey, currentUser, invalid, ok, query, route, rule } from "../http";
import { carts, deliveryConfig, locations, zoneForPostcode, type DeliveryConfig, type Zone } from "../shared-commerce";
import { priceCart } from "./cart";
import { calendarMonth, dayStateWithSlots, expressStatus, isoDate, isValidPostcode, nextAvailable, parseDate, pickupDates, slotStatus, type RuleConfig } from "./delivery-rules";

/** Customers' saved shopping location (guests keep theirs in the browser). */
export const shopperLocations = defineSlice<Record<string, { name: string; area?: string; postcode: string }>>("shopperLocations", () => ({
  usr_1001: { name: "Mont Kiara", area: "Kuala Lumpur", postcode: "50480" },
}));

/** Rule settings. Like the prototype's checkout calendar, every method books within the same window (windowDays). */
export const ruleConfig = (cfg: DeliveryConfig = deliveryConfig(), _methodId?: string): RuleConfig => ({
  windowDays: cfg.windowDays,
  orderCutoffHour: cfg.orderCutoffHour,
  expressCutoffHour: cfg.expressCutoffHour,
  holidays: cfg.holidays,
  closures: cfg.closures,
  booked: cfg.booked,
  slotCapacity: cfg.slotCapacity,
});

export const zoneView = (z: Zone | null) => (z ? { id: z.id, name: z.name } : null);
export const needsDate = (methodId: string) => methodId === "scheduled" || methodId === "special";
export const slotsFor = (methodId: string, cfg: DeliveryConfig = deliveryConfig()) =>
  methodId === "special" ? cfg.special.slots : methodId === "scheduled" ? cfg.scheduledWindows : [];

const fmtDay = (d: string) => parseDate(d).toLocaleDateString("en-MY", { weekday: "short", day: "numeric", month: "short" });

/** Every delivery / pickup method with its fee and availability for a postcode (and the shopper's cart). */
export function quoteMethods(postcode: string | null, request: Request, now = new Date()): DeliveryMethod[] {
  const cfg = deliveryConfig();
  const rc = ruleConfig(cfg);
  const zone = postcode ? zoneForPostcode(postcode) : null;
  const cart = carts().find((c) => c.id === cartKey(request));
  const user = currentUser(request);
  return cfg.shipping.filter((m) => m.enabled !== false).map((m) => {
    const group: DeliveryMethod["group"] = m.group === "delivery" ? "delivery" : "pickup";
    const base: DeliveryMethod = { id: m.id, label: m.label, group, fee: m.fee, baseFee: zone ? (zone.fees[m.id] ?? null) : m.fee, available: true, freeOver: m.freeOver, icon: m.icon, detail: m.detail };
    if (group === "pickup") return { ...base, fee: 0, available: cfg.pickupStores.length > 0, note: cfg.pickupStores.map((s) => s.name).join(" · ") };
    if (!zone) return { ...base, available: false, note: postcode ? "We don't deliver to this postcode yet" : "Enter your postcode first" };
    const zoneFee = zone.fees[m.id];
    if (zoneFee == null) return { ...base, fee: m.fee, available: false, freeOver: null, note: `Not offered in ${zone.name}` };
    const fee = cart ? (priceCart(cart, { user: user?.kind === "customer" ? user : null, postcode, methodId: m.id }).result?.totals.shipping ?? zoneFee) : zoneFee;
    const freeOver = m.id === "standard" ? zone.freeOver : null;
    if (m.id === "express") {
      const ex = expressStatus(zone, rc, now);
      return { ...base, fee, freeOver, available: ex.ok, note: ex.reason };
    }
    if (needsDate(m.id)) {
      const slots = slotsFor(m.id, cfg);
      if (!slots.length) return { ...base, fee, freeOver, available: false, note: "No time slots available right now" };
      // prototype methodState(): "next free" is the zone's next delivery day (or today)
      const next = nextAvailable(zone, rc, now) ?? isoDate(now);
      return { ...base, fee, freeOver, available: true, note: `Select your preferred date · next free ${fmtDay(next)}` };
    }
    const next = nextAvailable(zone, rc, now);
    return next ? { ...base, fee, freeOver, available: true, note: `Arrives ${fmtDay(next)}, 9 am – 6 pm` } : { ...base, fee, freeOver, available: false, note: "No delivery dates available" };
  });
}

function outOfArea(postcode: string) {
  return rule("OUT_OF_AREA", `We don't deliver to ${postcode} yet.`);
}

export const handlers: RequestHandler[] = [
  route("delivery.locations", ({ request }) => {
    const q = (query(request).get("q") ?? "").trim().toLowerCase();
    const all = locations();
    const hits = q ? all.filter((l) => l.name.toLowerCase().includes(q) || (l.area ?? "").toLowerCase().includes(q) || l.postcode.startsWith(q)).slice(0, 8) : all;
    return ok(hits.map((l) => {
      const z = zoneForPostcode(l.postcode);
      return { ...l, zone: zoneView(z), available: !!z };
    }));
  }),

  route("delivery.setLocation", async ({ request }) => {
    const b = await body<{ name?: string; area?: string; postcode?: string }>(request);
    const postcode = String(b.postcode ?? "").trim();
    if (!isValidPostcode(postcode)) return invalid({ postcode: "Postcode should be 5 digits" });
    const z = zoneForPostcode(postcode);
    if (!z) return rule("OUT_OF_AREA", "Sorry, we are not available at this location yet.");
    const loc = { name: (b.name || postcode).trim(), area: b.area?.trim() || undefined, postcode };
    const user = currentUser(request);
    if (user?.kind === "customer") {
      shopperLocations()[user.id] = loc;
      persist();
    }
    return ok({ ...loc, zone: zoneView(z), standardFee: z.fees.standard ?? null, freeOver: z.freeOver });
  }),

  route("delivery.quote", ({ request }) => {
    const postcode = (query(request).get("postcode") ?? "").trim();
    // no postcode yet: the options with their default fees ("From RM12.00"), none bookable
    if (!postcode) return ok({ postcode: "", zone: null, methods: quoteMethods(null, request) });
    if (!isValidPostcode(postcode)) return invalid({ postcode: "Postcode should be 5 digits" });
    const z = zoneForPostcode(postcode);
    if (!z) return outOfArea(postcode);
    const rc = ruleConfig();
    return ok({
      postcode,
      zone: zoneView(z),
      areas: z.areas,
      days: z.days,
      leadDays: z.leadDays,
      freeOver: z.freeOver,
      orderCutoffHour: rc.orderCutoffHour,
      nextAvailable: nextAvailable(z, rc, new Date()),
      methods: quoteMethods(postcode, request),
    });
  }),

  route("delivery.calendar", ({ request }) => {
    const q = query(request);
    const postcode = (q.get("postcode") ?? "").trim();
    const method = q.get("method") ?? "scheduled";
    const z = zoneForPostcode(postcode);
    if (!z) return isValidPostcode(postcode) ? outOfArea(postcode) : invalid({ postcode: "Postcode should be 5 digits" });
    const cfg = deliveryConfig();
    const rc = ruleConfig(cfg, method);
    const now = new Date();
    const month = /^\d{4}-\d{2}$/.test(q.get("month") ?? "") ? q.get("month")! : isoDate(now).slice(0, 7);
    const slots = slotsFor(method, cfg);
    const days = calendarMonth(z, rc, month, slots, now);
    const first = nextAvailable(z, rc, now, slots);
    const last = new Date(now);
    last.setDate(last.getDate() + rc.windowDays);
    return ok({
      month,
      zone: zoneView(z),
      firstBookable: first,
      lastBookable: isoDate(last),
      firstMonth: isoDate(now).slice(0, 7),
      lastMonth: isoDate(last).slice(0, 7),
      days,
      zoneDays: z.days,
      leadDays: z.leadDays,
      orderCutoffHour: rc.orderCutoffHour,
    });
  }),

  route("delivery.slots", ({ request }) => {
    const q = query(request);
    const postcode = (q.get("postcode") ?? "").trim();
    const method = q.get("method") ?? "scheduled";
    const date = q.get("date") ?? "";
    const z = zoneForPostcode(postcode);
    if (!z) return isValidPostcode(postcode) ? outOfArea(postcode) : invalid({ postcode: "Postcode should be 5 digits" });
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return invalid({ date: "Choose a date" });
    const cfg = deliveryConfig();
    const rc = ruleConfig(cfg, method);
    const slots = slotsFor(method, cfg);
    const day = dayStateWithSlots(z, rc, date, slots, new Date());
    return ok(slots.map((slot) => ({ slot, state: day.state !== "available" ? "full" : slotStatus(z, rc, date, slot) })));
  }),

  route("delivery.pickupStores", () => {
    const cfg = deliveryConfig();
    const pickupOn = cfg.shipping.some((m) => m.group !== "delivery" && m.enabled !== false);
    return ok({ stores: pickupOn ? cfg.pickupStores : [], slots: cfg.pickupSlots, dates: pickupDates(ruleConfig(cfg), new Date()) });
  }),
];
