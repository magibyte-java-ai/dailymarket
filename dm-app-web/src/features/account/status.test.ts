import { describe, expect, it } from "vitest";
import type { Order } from "@/api/types";
import { canReportProblem, claimDeadline, customerStatusOf, paymentMethodText, statusTimeline } from "./status";

const pay = (status: Order["payment"]["status"]) => ({ status, method: "" });

describe("customerStatusOf", () => {
  it("maps backend status + payment to the shopper's tabs", () => {
    expect(customerStatusOf({ status: "ordered", payment: pay("unpaid") })).toBe("unpaid");
    expect(customerStatusOf({ status: "confirmed", payment: pay("failed") })).toBe("unpaid");
    expect(customerStatusOf({ status: "ordered", payment: pay("cod_due") })).toBe("processing");
    expect(customerStatusOf({ status: "packed", payment: pay("paid") })).toBe("processing");
    expect(customerStatusOf({ status: "in_transit", payment: pay("paid") })).toBe("shipping");
    expect(customerStatusOf({ status: "delivered", payment: pay("paid") })).toBe("delivered");
    expect(customerStatusOf({ status: "canceled", payment: pay("refunded") })).toBe("canceled");
  });
  it("prefers the server's customerStatus", () => {
    expect(customerStatusOf({ status: "ordered", payment: pay("paid"), customerStatus: "unpaid" })).toBe("unpaid");
  });
});

describe("statusTimeline", () => {
  const h = (status: Order["status"], at: string, note?: string) => ({ status, at, note });
  it("marks steps done up to the current status", () => {
    const steps = statusTimeline({ status: "packed", history: [h("ordered", "2026-11-01T01:00:00Z"), h("confirmed", "2026-11-01T02:00:00Z"), h("packed", "2026-11-01T03:00:00Z")] });
    expect(steps.map((s) => [s.status, s.done, s.current])).toEqual([
      ["ordered", true, false], ["confirmed", true, false], ["packed", true, true], ["in_transit", false, false], ["delivered", false, false],
    ]);
  });
  it("ends a canceled order with the cancel step and reason", () => {
    const steps = statusTimeline({ status: "canceled", history: [h("ordered", "2026-11-01T01:00:00Z"), h("canceled", "2026-11-01T02:00:00Z", "Ordered by mistake")] });
    expect(steps.map((s) => s.status)).toEqual(["ordered", "canceled"]);
    expect(steps[1]).toMatchObject({ current: true, note: "Ordered by mistake" });
  });
});

describe("claim window", () => {
  const delivered = (iso: string) => ({ status: "delivered" as const, history: [{ status: "delivered" as const, at: iso }] });
  it("allows reports within 3 days of delivery", () => {
    const at = "2026-11-20T10:00:00Z";
    expect(claimDeadline(delivered(at))?.toISOString()).toBe("2026-11-23T10:00:00.000Z");
    expect(canReportProblem(delivered(at), Date.parse("2026-11-23T09:59:00Z"))).toBe(true);
    expect(canReportProblem(delivered(at), Date.parse("2026-11-23T10:01:00Z"))).toBe(false);
  });
  it("never for orders that aren't delivered", () => {
    expect(canReportProblem({ status: "in_transit", history: [] })).toBe(false);
  });
});

describe("paymentMethodText", () => {
  it("describes Malaysian payment methods", () => {
    expect(paymentMethodText({ payment: pay("paid"), paymentMethod: { type: "fpx", bank: "Maybank2u" } })).toBe("FPX online banking · Maybank2u");
    expect(paymentMethodText({ payment: pay("paid"), paymentMethod: { type: "ewallet", wallet: "tng" } })).toBe("Touch 'n Go eWallet");
    expect(paymentMethodText({ payment: pay("cod_due"), paymentMethod: { type: "cod" } })).toBe("Cash on delivery");
  });
});
