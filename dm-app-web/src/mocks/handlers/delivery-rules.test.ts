import { describe, expect, it } from "vitest";
import { calendarMonth, dayStateWithSlots, dayStatus, earliestDate, expressStatus, hash, isoDate, nextAvailable, pickupDates, slotStatus, type RuleConfig, type RuleZone } from "./delivery-rules";

const zoneA: RuleZone = { id: "A", name: "KL City Centre", days: [0, 1, 2, 3, 4, 5, 6], leadDays: 1, fees: { standard: 8, express: 18, scheduled: 10, special: 15 }, freeOver: 120 };
const zoneD: RuleZone = { id: "D", name: "Outer Klang Valley", days: [2, 4, 6], leadDays: 2, fees: { standard: 18, express: null, scheduled: 20, special: 28 }, freeOver: 250 };
const cfg: RuleConfig = {
  windowDays: 45,
  orderCutoffHour: 14,
  expressCutoffHour: 16,
  holidays: { "2026-12-25": "Christmas Day" },
  closures: { "2026-12-08": "Stocktake: no deliveries" },
};
// Saturday 28 Nov 2026, 10 am local time
const morning = new Date(2026, 10, 28, 10, 0);
const afternoon = new Date(2026, 10, 28, 15, 0);

/** First date from `from` whose deterministic "fully booked" simulation is off, so tests are about the rule under test. */
const notSimFull = (d: string, z: RuleZone) => hash(d + z.id) % 7 !== 3;

describe("delivery calendar rules", () => {
  it("greys out past dates and the notice period", () => {
    expect(dayStatus(zoneA, cfg, "2026-11-27", morning).state).toBe("past");
    expect(dayStatus(zoneA, cfg, "2026-11-28", morning)).toEqual({ state: "past", reason: "Needs 1 day notice (order before 2 pm)" });
  });

  it("moves the earliest date one day later after the 2 pm cutoff", () => {
    expect(isoDate(earliestDate(zoneA, cfg, morning))).toBe("2026-11-29");
    expect(isoDate(earliestDate(zoneA, cfg, afternoon))).toBe("2026-11-30");
    expect(dayStatus(zoneA, cfg, "2026-11-29", afternoon).state).toBe("past");
    expect(isoDate(earliestDate(zoneD, cfg, morning))).toBe("2026-11-30");
  });

  it("blocks dates beyond the booking window", () => {
    expect(dayStatus(zoneA, cfg, "2027-01-13", morning)).toEqual({ state: "beyond", reason: "Bookable up to 45 days ahead" });
  });

  it("blocks holidays and store closures", () => {
    expect(dayStatus(zoneA, cfg, "2026-12-25", morning)).toEqual({ state: "holiday", reason: "Christmas Day" });
    expect(dayStatus(zoneA, cfg, "2026-12-08", morning)).toEqual({ state: "holiday", reason: "Stocktake: no deliveries" });
  });

  it("blocks weekdays the zone isn't served", () => {
    // 30 Nov 2026 is a Monday; zone D runs Tue / Thu / Sat
    expect(dayStatus(zoneD, cfg, "2026-11-30", morning)).toEqual({ state: "closed", reason: "No Outer Klang Valley deliveries on Monday" });
  });

  it("simulates fully booked days deterministically", () => {
    const month = calendarMonth(zoneA, cfg, "2026-12", [], morning);
    const full = month.filter((d) => d.state === "full");
    expect(full.length).toBeGreaterThan(0);
    full.forEach((d) => expect(hash(d.date + "A") % 7).toBe(3));
    expect(calendarMonth(zoneA, cfg, "2026-12", [], morning)).toEqual(month);
  });

  it("marks a day full when every slot is booked to capacity", () => {
    const date = ["2026-12-01", "2026-12-02", "2026-12-03", "2026-12-04"].find((d) => notSimFull(d, zoneA) && dayStatus(zoneA, cfg, d, morning).state === "available")!;
    const slots = ["Morning (9 am – 1 pm)", "Afternoon (1 pm – 6 pm)"];
    const booked = Object.fromEntries(slots.map((s) => [`A|${date}|${s}`, 20]));
    const capped = { ...cfg, booked, slotCapacity: 20 };
    slots.forEach((s) => expect(slotStatus(zoneA, capped, date, s)).toBe("full"));
    expect(dayStateWithSlots(zoneA, capped, date, slots, morning)).toEqual({ state: "full", reason: "All slots fully booked" });
  });

  it("lists a whole month and finds the next available date", () => {
    expect(calendarMonth(zoneA, cfg, "2026-11", [], morning)).toHaveLength(30);
    const next = nextAvailable(zoneD, cfg, morning)!;
    expect(dayStatus(zoneD, cfg, next, morning).state).toBe("available");
    expect(next >= "2026-12-01").toBe(true); // Tue 1 Dec is zone D's first run after 2 days' notice
  });
});

describe("express delivery", () => {
  it("is same-day before the 4 pm cutoff in zones that offer it", () => {
    expect(expressStatus(zoneA, cfg, morning)).toEqual({ ok: true, reason: "Arrives today, within 4 hours" });
    expect(expressStatus(zoneA, cfg, new Date(2026, 10, 28, 16, 5)).ok).toBe(false);
    expect(expressStatus(zoneD, cfg, morning)).toEqual({ ok: false, reason: "Not offered in Outer Klang Valley" });
    expect(expressStatus(zoneA, cfg, new Date(2026, 11, 25, 9)).reason).toBe("No express today (holiday)");
    expect(expressStatus(null, cfg, morning).ok).toBe(false);
  });
});

describe("pickup dates", () => {
  it("offers the next 7 days from tomorrow, like the prototype", () => {
    const dates = pickupDates(cfg, new Date(2026, 11, 6, 9));
    expect(dates).toHaveLength(7);
    expect(dates[0]).toBe("2026-12-07");
    expect(dates[6]).toBe("2026-12-13");
  });
});
