import { describe, expect, it } from "vitest";
import {
  codAllowed,
  computeTotals,
  couponDiscount,
  couponProblem,
  couponState,
  maxQtyFor,
  pointsRedeemable,
  PRICING_DEFAULTS,
  promotionSavings,
  shippingFee,
  type PricingLine,
  type PricingMethod,
  type PricingZone,
} from "./pricing-rules";

const zoneA: PricingZone = { id: "A", name: "KL City Centre", fees: { standard: 8, express: 18, scheduled: 10, special: 15 }, freeOver: 120 };
const zoneD: PricingZone = { id: "D", name: "Outer Klang Valley", fees: { standard: 18, express: null, scheduled: 20, special: 28 }, freeOver: 250 };
const standard: PricingMethod = { id: "standard", group: "delivery", fee: 12, freeOver: 168 };
const express: PricingMethod = { id: "express", group: "delivery", fee: 30, freeOver: null };
const pickup: PricingMethod = { id: "pickup", group: "collect", fee: 0, freeOver: null };

const fish = (qty: number, unitPrice = 20, weighed = true): PricingLine => ({ productId: "grouper", category: "fish", qty, unitPrice, weighed });
const ready = (qty: number, unitPrice = 10): PricingLine => ({ productId: "rendang", category: "ready", qty, unitPrice, weighed: false });

describe("computeTotals", () => {
  it("follows total = subtotal − discount − promoTotal + shipping + sst − pointsAmount − walletAmount", () => {
    const { totals: t } = computeTotals({
      lines: [fish(2), ready(2), { productId: "prawn", category: "shellfish", qty: 1, unitPrice: 30, weighed: true }],
      coupon: { code: "SAVE10", type: "percent", value: 10, min: 0 },
      promotions: [{ id: "flash", name: "15% off shellfish", type: "percent", value: 15, products: [], categories: ["shellfish"] }],
      method: standard,
      zone: zoneA,
      rewards: { isCustomer: true, usePoints: true, pointsBalance: 1000, useWallet: true, walletBalance: 5 },
    });
    expect(t.subtotal).toBe(90);
    expect(t.discount).toBe(9);
    expect(t.promoTotal).toBe(4.5);
    expect(t.shipping).toBe(8); // net 81 < RM120
    expect(t.sst).toBe(1); // 5% of RM20 ready food
    expect(t.pointsAmount).toBe(10); // 1000 points = RM10, under 50% of items
    expect(t.pointsUsed).toBe(1000);
    expect(t.walletAmount).toBe(5);
    const formula = t.subtotal - t.discount - t.promoTotal + (t.shipping ?? 0) + t.sst - t.pointsAmount - t.walletAmount;
    expect(t.total).toBeCloseTo(formula, 2);
    expect(t.total).toBe(70.5);
    expect(t.pointsToEarn).toBe(70);
    expect(t.itemCount).toBe(5);
  });

  it("leaves shipping null when no method is chosen, but still reports free-delivery progress", () => {
    const { totals: t } = computeTotals({ lines: [fish(2)], standard, zone: zoneA });
    expect(t.shipping).toBeNull();
    expect(t.freeOver).toBe(120);
    expect(t.amountToFreeShipping).toBe(80);
    expect(t.total).toBe(40);
  });

  it("uses the default free-delivery threshold without a zone", () => {
    const { totals: t } = computeTotals({ lines: [fish(1)], standard });
    expect(t.freeOver).toBe(168);
    expect(t.amountToFreeShipping).toBe(148);
  });

  it("gives free standard delivery over the zone threshold", () => {
    const { totals: t } = computeTotals({ lines: [fish(6)], method: standard, zone: zoneA });
    expect(t.shipping).toBe(0);
    expect(t.shippingSaved).toBe(0); // prototype: only a free-delivery coupon shows the struck-through fee
    expect(t.amountToFreeShipping).toBe(0);
  });

  it("counts the coupon discount (not promotions) towards the free-delivery threshold", () => {
    // 130 − 13 (10%) = 117 < 120 → fee applies
    const { totals: t } = computeTotals({ lines: [fish(1, 130)], coupon: { code: "SAVE10", type: "percent", value: 10, min: 0 }, method: standard, zone: zoneA });
    expect(t.shipping).toBe(8);
    expect(t.amountToFreeShipping).toBe(3);
  });

  it("never makes express or scheduled free and marks methods not offered in the zone", () => {
    expect(computeTotals({ lines: [fish(10)], method: express, zone: zoneA }).totals.shipping).toBe(18);
    const d = computeTotals({ lines: [fish(1)], method: express, zone: zoneD });
    expect(d.methodUnavailable).toBe(true);
    expect(d.totals.shipping).toBeNull();
  });

  it("makes delivery free with a free-shipping coupon over its minimum", () => {
    const r = computeTotals({ lines: [fish(3)], coupon: { code: "FREEDEL5", type: "freeship", value: 0, min: 50 }, method: standard, zone: zoneA });
    expect(r.totals.shipping).toBe(0);
    expect(r.totals.shippingSaved).toBe(8);
    expect(r.totals.discount).toBe(0);
    expect(r.couponApplied).toBe(true);
    const under = computeTotals({ lines: [fish(2)], coupon: { code: "FREEDEL5", type: "freeship", value: 0, min: 50 }, method: standard, zone: zoneA });
    expect(under.totals.shipping).toBe(8);
    expect(under.couponApplied).toBe(false);
  });

  it("does not apply a coupon below its minimum spend", () => {
    const r = computeTotals({ lines: [fish(1)], coupon: { code: "FRESH5", type: "fixed", value: 5, min: 40 } });
    expect(r.totals.discount).toBe(0);
    expect(r.couponApplied).toBe(false);
  });

  it("charges SST only on taxable categories", () => {
    expect(computeTotals({ lines: [fish(5)] }).totals.sst).toBe(0);
    expect(computeTotals({ lines: [ready(3, 12.5)] }).totals.sst).toBe(1.88);
    expect(computeTotals({ lines: [{ productId: "x", category: "frozen", qty: 1, unitPrice: 20, weighed: false }, { productId: "y", category: "dry", qty: 1, unitPrice: 10, weighed: false }] }).totals.sst).toBe(1.5);
  });

  it("holds 10% extra on items sold by weight", () => {
    expect(computeTotals({ lines: [fish(2, 39), ready(1)] }).totals.weightHold).toBe(7.8);
    expect(computeTotals({ lines: [ready(1)] }).totals.weightHold).toBe(0);
  });

  it("ignores points and wallet for guests and below the minimum points", () => {
    const guest = computeTotals({ lines: [fish(5)], rewards: { isCustomer: false, usePoints: true, pointsBalance: 5000, useWallet: true, walletBalance: 50 } });
    expect(guest.totals.pointsAmount).toBe(0);
    expect(guest.totals.walletAmount).toBe(0);
    const few = computeTotals({ lines: [fish(5)], rewards: { isCustomer: true, usePoints: true, pointsBalance: 499, useWallet: false, walletBalance: 0 } });
    expect(few.totals.pointsAmount).toBe(0); // prototype: points can be used from 500
    const enough = computeTotals({ lines: [fish(5)], rewards: { isCustomer: true, usePoints: true, pointsBalance: 500, useWallet: false, walletBalance: 0 } });
    expect(enough.totals.pointsAmount).toBe(5);
  });

  it("caps points at half the items and the wallet at what is left to pay", () => {
    const { totals: t } = computeTotals({ lines: [fish(1, 20)], rewards: { isCustomer: true, usePoints: true, pointsBalance: 50_000, useWallet: true, walletBalance: 100 } });
    expect(t.pointsAmount).toBe(10);
    expect(t.walletAmount).toBe(10);
    expect(t.total).toBe(0);
  });

  it("returns zero totals for an empty selection", () => {
    const { totals: t } = computeTotals({ lines: [], method: standard, zone: zoneA });
    expect(t).toMatchObject({ subtotal: 0, total: 0, shipping: 0, itemCount: 0, amountToFreeShipping: 0 });
  });

  it("charges nothing for pickup", () => {
    expect(computeTotals({ lines: [fish(1)], method: pickup, zone: null }).totals.shipping).toBe(0);
  });
});

describe("shippingFee", () => {
  it("prices by zone and falls back to the method fee without a zone", () => {
    expect(shippingFee(standard, zoneA, 50)).toBe(8);
    expect(shippingFee(standard, zoneD, 50)).toBe(18);
    expect(shippingFee(standard, zoneD, 250)).toBe(0);
    expect(shippingFee(standard, null, 50)).toBe(12);
    expect(shippingFee(standard, null, 168)).toBe(0);
    expect(shippingFee(express, zoneD, 50)).toBeNull();
  });
});

describe("couponDiscount", () => {
  it("handles percent and fixed coupons", () => {
    expect(couponDiscount({ code: "P", type: "percent", value: 15, min: 80 }, 100)).toBe(15);
    expect(couponDiscount({ code: "P", type: "percent", value: 15, min: 80 }, 79.99)).toBe(0);
    expect(couponDiscount({ code: "F", type: "fixed", value: 20, min: 0 }, 12)).toBe(12);
  });
});

describe("promotionSavings", () => {
  const lines: PricingLine[] = [{ productId: "wings", category: "chicken", qty: 5, unitPrice: 8, weighed: false }, fish(1)];
  it("applies buy-1-free-1 per pair", () => {
    expect(promotionSavings([{ id: "b", name: "B1F1", type: "bogo", value: 1, products: [], categories: ["chicken"] }], lines, 60)).toEqual([{ id: "b", name: "B1F1", amount: 16 }]);
  });
  it("applies buy-N-get-M and threshold promotions", () => {
    expect(promotionSavings([{ id: "x", name: "Buy 2 get 1", type: "bxgy", value: 0, buy: 2, get: 1, products: ["wings"], categories: [] }], lines, 60)[0].amount).toBe(8);
    expect(promotionSavings([{ id: "t", name: "RM5 off over RM50", type: "threshold", value: 5, min: 50, products: [], categories: [] }], lines, 60)[0].amount).toBe(5);
    expect(promotionSavings([{ id: "t", name: "RM5 off over RM50", type: "threshold", value: 5, min: 50, products: [], categories: [] }], lines, 40)).toEqual([]);
  });
});

describe("couponProblem", () => {
  const now = new Date("2026-11-28T10:00:00");
  const save10 = { code: "SAVE10", type: "percent" as const, value: 10, min: 0, maxUses: 5, expiresAt: "2026-12-31" };
  it("accepts a valid coupon", () => {
    expect(couponProblem({ coupon: save10, used: 3, subtotal: 10, now })).toBeNull();
    expect(couponState({ coupon: save10, used: 3, subtotal: 10, now })).toBe("active");
  });
  it("explains why a coupon can't be used", () => {
    expect(couponProblem({ coupon: null, used: 0, subtotal: 10, now })?.reason).toBe("PROMO_NOT_FOUND");
    expect(couponProblem({ coupon: { ...save10, expiresAt: "2026-11-10" }, used: 0, subtotal: 10, now })).toEqual({ reason: "PROMO_EXPIRED", message: "SAVE10 expired on 2026-11-10." });
    expect(couponProblem({ coupon: save10, used: 5, subtotal: 10, now })?.reason).toBe("PROMO_USED_UP");
    expect(couponProblem({ coupon: { ...save10, min: 40 }, used: 0, subtotal: 28, now })).toEqual({ reason: "PROMO_MIN_SPEND", message: "Add RM12.00 more to use SAVE10." });
    expect(couponProblem({ coupon: { ...save10, startsAt: "2026-12-01" }, used: 0, subtotal: 10, now })?.reason).toBe("PROMO_NOT_STARTED");
    expect(couponState({ coupon: { ...save10, expiresAt: "2026-11-27" }, used: 0, subtotal: 0, now })).toBe("expired");
    expect(couponState({ coupon: save10, used: 5, subtotal: 0, now })).toBe("used");
  });
  it("applies maxUses as the total limit and perCustomer per shopper", () => {
    expect(couponProblem({ coupon: { ...save10, maxUses: 100, perCustomer: 1 }, used: 1, usedTotal: 10, subtotal: 10, now })?.reason).toBe("PROMO_USED_UP");
    expect(couponProblem({ coupon: { ...save10, maxUses: 10, perCustomer: 3 }, used: 0, usedTotal: 10, subtotal: 10, now })?.reason).toBe("PROMO_USED_UP");
    expect(couponProblem({ coupon: { ...save10, maxUses: 100, perCustomer: 3 }, used: 2, usedTotal: 50, subtotal: 10, now })).toBeNull();
    expect(couponProblem({ coupon: { ...save10, firstOrderOnly: true }, used: 0, subtotal: 10, now, hasOrdered: true })?.reason).toBe("PROMO_FIRST_ORDER");
  });
  it("is still valid on its last day", () => {
    expect(couponProblem({ coupon: { ...save10, expiresAt: "2026-11-28" }, used: 0, subtotal: 10, now: new Date("2026-11-28T23:00:00") })).toBeNull();
  });
});

describe("payment and quantity rules", () => {
  it("limits cash on delivery to delivery orders up to RM300", () => {
    expect(codAllowed(300, "delivery").ok).toBe(true);
    expect(codAllowed(300.01, "delivery")).toEqual({ ok: false, reason: "Up to RM300.00 only" });
    expect(codAllowed(50, "pickup").ok).toBe(false);
  });
  it("caps a line at stock and 10", () => {
    expect(maxQtyFor(3)).toBe(3);
    expect(maxQtyFor(40)).toBe(10);
    expect(maxQtyFor(undefined)).toBe(0);
  });
  it("redeems whole ringgit of points", () => {
    expect(pointsRedeemable(1250, 100, PRICING_DEFAULTS)).toBe(12);
    expect(pointsRedeemable(1250, 10, PRICING_DEFAULTS)).toBe(5);
  });
});
