import { describe, expect, it } from "vitest";
import type { Order } from "@/api/types";
import {
  AdjustError, DEFAULT_ROLES, ORDER_STATUS_LABEL, PERMISSIONS, canAdjust, canMove, computeAdjustment, csvCell, expandPermissions, fillTemplate, isLagging,
  nextStatuses, paidLeft, refundableAmount, templateFields, toCsv,
} from "./logic";

describe("order status transitions", () => {
  it("moves one stage at a time", () => {
    expect(nextStatuses("ordered")).toEqual(["confirmed", "canceled"]);
    expect(canMove("ordered", "confirmed")).toBe(true);
    expect(canMove("ordered", "packed")).toBe(false);
    expect(canMove("packed", "in_transit")).toBe(true);
    expect(canMove("in_transit", "delivered")).toBe(true);
  });

  it("lets staff cancel up to packed, not after it left the store", () => {
    expect(canMove("confirmed", "canceled")).toBe(true);
    expect(canMove("packed", "canceled")).toBe(true);
    expect(canMove("in_transit", "canceled")).toBe(false);
    expect(nextStatuses("delivered")).toEqual([]);
    expect(nextStatuses("canceled")).toEqual([]);
  });

  it("locks adjustments from in_transit", () => {
    expect(canAdjust("packed")).toBe(true);
    expect(canAdjust("in_transit")).toBe(false);
    expect(canAdjust("delivered")).toBe(false);
  });

  it("flags lagging orders per stage (prototype: > 2 h ordered, 12 h confirmed, 6 h packed, 8 h out for delivery)", () => {
    expect(isLagging("ordered", 1.5)).toBe(false);
    expect(isLagging("ordered", 2.5)).toBe(true);
    expect(isLagging("confirmed", 12)).toBe(false);
    expect(isLagging("confirmed", 13)).toBe(true);
    expect(isLagging("packed", 7)).toBe(true);
    expect(isLagging("in_transit", 8.5)).toBe(true);
    expect(isLagging("delivered", 100)).toBe(false);
  });

  it("names the stages like the prototype", () => {
    expect(ORDER_STATUS_LABEL.ordered).toBe("Ordered");
    expect(ORDER_STATUS_LABEL.in_transit).toBe("Out for delivery");
  });
});

describe("packing adjustment math", () => {
  const lines = [
    { index: 0, name: "Grouper", lineTotal: 45, weighed: true, estGrams: 500 },
    { index: 1, name: "Prawns", lineTotal: 30, weighed: false },
    { index: 2, name: "Squid", lineTotal: 20, weighed: true, estGrams: 400 },
  ];
  const base = { total: 107, previousDue: 107, weightHold: 7 };

  it("prices weighed lines by actual grams and refunds the difference", () => {
    const r = computeAdjustment(lines, [{ index: 0, actualGrams: 480, outcome: "as-ordered" }], { ...base, method: "fpx" });
    expect(r.changes[0].finalLineTotal).toBe(43.2);
    expect(r.changes[0].delta).toBe(-1.8);
    expect(r.finalTotal).toBe(105.2);
    expect(r.difference).toBe(-1.8);
    expect(r.settlement).toBe("refund");
  });

  it("charges nothing for unavailable items and keeps substitutes at the line price", () => {
    const r = computeAdjustment(lines, [
      { index: 1, outcome: "unavailable" },
      { index: 2, outcome: "substituted", substituteName: "Sotong large" },
    ], { ...base, method: "ewallet" });
    expect(r.changes.map((c) => c.finalLineTotal)).toEqual([0, 20]);
    expect(r.finalTotal).toBe(77);
    expect(r.difference).toBe(-30);
  });

  it("takes extra weight from the hold, up to the hold, for any online payment", () => {
    const r = computeAdjustment(lines, [{ index: 0, actualGrams: 600, outcome: "as-ordered" }], { ...base, method: "card" });
    expect(r.difference).toBe(9);
    expect(r.settlement).toBe("charge");
    expect(r.chargedFromHold).toBe(7);
    expect(computeAdjustment(lines, [{ index: 0, actualGrams: 520, outcome: "as-ordered" }], { ...base, method: "fpx" }).chargedFromHold).toBe(1.8);
  });

  it("records an unnamed substitute as “Similar item”", () => {
    const r = computeAdjustment(lines, [{ index: 2, outcome: "substituted", substituteName: " " }], base);
    expect(r.changes[0].substituteName).toBe("Similar item");
    expect(r.changes[0].finalLineTotal).toBe(20);
  });

  it("settles cash on delivery as the amount the driver collects", () => {
    const r = computeAdjustment(lines, [{ index: 2, actualGrams: 300, outcome: "as-ordered" }], { ...base, method: "cod" });
    expect(r.settlement).toBe("cod_amount");
    expect(r.finalTotal).toBe(102);
  });

  it("is relative to an earlier adjustment and never below zero", () => {
    const again = computeAdjustment([{ ...lines[0], currentFinal: 43.2 }], [{ index: 0, actualGrams: 500, outcome: "as-ordered" }], { total: 45, previousDue: 43.2, method: "fpx" });
    expect(again.changes[0].delta).toBe(1.8);
    expect(again.difference).toBe(1.8);
    const zero = computeAdjustment([lines[1]], [{ index: 1, outcome: "unavailable" }], { total: 10, previousDue: 10 });
    expect(zero.finalTotal).toBe(0);
  });

  it("validates like the backend", () => {
    expect(() => computeAdjustment(lines, [{ index: 0, actualGrams: -5, outcome: "as-ordered" }], base)).toThrow(AdjustError);
    expect(() => computeAdjustment(lines, [{ index: 9, outcome: "as-ordered" }], base)).toThrow(/no item 9/);
    expect(() => computeAdjustment(lines, [{ index: 0, outcome: "as-ordered" }, { index: 0, outcome: "unavailable" }], base)).toThrow(/twice/);
  });
});

describe("refundable amount", () => {
  const order = (patch: Partial<Order>) => ({
    payment: { status: "paid", method: "FPX" }, totals: { total: 100 } as Order["totals"], finalTotal: null, refunds: [], paymentMethod: { type: "fpx" }, ...patch,
  }) as Pick<Order, "payment" | "totals" | "finalTotal" | "refunds" | "paymentMethod">;

  it("is the final total (or total) minus earlier refunds, like the prototype", () => {
    expect(refundableAmount(order({ refunds: [{ id: "r", amount: 30, to: "wallet", at: "", status: "completed" }] }))).toBe(70);
    expect(refundableAmount(order({ finalTotal: 95.5 }))).toBe(95.5);
  });
  it("gives nothing back on cancel for unpaid cash-on-delivery orders", () => {
    expect(paidLeft(order({ payment: { status: "cod_due", method: "COD" }, paymentMethod: { type: "cod" } }))).toBe(0);
    expect(paidLeft(order({}))).toBe(100);
  });
});

describe("staff permissions", () => {
  it("uses the prototype's six permissions and five roles", () => {
    expect(PERMISSIONS.map((p) => p.id)).toEqual(["orders", "catalog", "marketing", "customers", "reports", "settings"]);
    expect(DEFAULT_ROLES.map((r) => [r.id, r.label])).toEqual([["owner", "Owner"], ["manager", "Store manager"], ["packer", "Packer"], ["support", "Customer service"], ["marketing", "Marketing"]]);
    expect(DEFAULT_ROLES.find((r) => r.id === "packer")!.permissions).toEqual(["orders"]);
  });
  it("grants the finer keys other areas check", () => {
    expect(expandPermissions(["catalog", "customers", "settings"]).sort()).toEqual(["catalog", "content", "customers", "inventory", "products", "reviews", "settings"]);
    expect(expandPermissions(["*"])).toEqual(["*"]);
  });
});

describe("CSV building", () => {
  it("quotes commas, quotes and newlines", () => {
    expect(csvCell('Wild Grouper | "Kerapu", 500 g')).toBe('"Wild Grouper | ""Kerapu"", 500 g"');
    expect(csvCell(null)).toBe("");
    expect(csvCell(12.5)).toBe("12.5");
  });
  it("neutralises spreadsheet formulas but keeps negative numbers", () => {
    expect(csvCell("=SUM(A1)")).toBe(`"'=SUM(A1)"`);
    expect(csvCell("-3.60")).toBe("-3.60");
  });
  it("joins header and rows with newlines", () => {
    expect(toCsv(["a", "b"], [[1, "x,y"], [2, null]])).toBe('a,b\n1,"x,y"\n2,\n');
  });
});

describe("notification templates", () => {
  it("lists and fills placeholders", () => {
    expect(templateFields("order.out_for_delivery")).toEqual(["orderId", "driver"]);
    expect(fillTemplate("Order {orderId} with {driver}", { orderId: "DM-1" })).toBe("Order DM-1 with {driver}");
  });
});
