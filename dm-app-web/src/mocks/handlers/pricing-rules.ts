/*
 * Pure pricing rules for the mock cart / checkout (ported from prototype/js/store.js getTotals and
 * prototype/js/commerce-ext.js). No slices, no I/O: everything comes in as arguments so it is unit-tested.
 *
 *   total = subtotal − discount − promoTotal + shipping + sst − pointsAmount − walletAmount
 *
 * - coupon discount: percent of the subtotal or a fixed amount (capped at the subtotal); "shipping"/"freeship"
 *   coupons make delivery free instead. Only applies when subtotal ≥ coupon.min.
 * - automatic promotions: percent off matching lines, fixed off per unit, buy-1-free-N (bogo/bxgy), basket threshold.
 * - delivery: zone fee per method (null = not offered), free standard delivery over the zone's threshold
 *   (net = subtotal − discount), pickup is free.
 * - SST: 5% of taxable categories (ready / dry / frozen); fresh food is exempt.
 * - points: from minPointsToRedeem, worth pointValue each, whole ringgit, up to maxRedeemRatio of the items.
 * - wallet: up to what is left to pay.
 * - weight hold: 10% extra authorised on items sold by weight (released after packing).
 * - COD: delivery only, up to RM300.
 */
import type { PromotionApplied, Totals } from "@/api/types";

export const round2 = (n: number) => Math.round((n + Number.EPSILON) * 100) / 100;

export const PRICING_DEFAULTS = {
  taxRate: 0.05,
  taxableCategories: ["ready", "dry", "frozen"],
  weightHoldRate: 0.1,
  codMax: 300,
  maxQtyPerLine: 10,
  pointValue: 0.01, // 100 points = RM1 off
  minPointsToRedeem: 500, // prototype commerce-ext.js RULES.minPointsRedeem
  maxRedeemRatio: 0.5,
  pointsPerRinggit: 1,
};
export type PricingSettings = typeof PRICING_DEFAULTS;

export interface PricingLine {
  productId: string;
  category: string;
  qty: number;
  /** variant price + option extras */
  unitPrice: number;
  weighed: boolean;
}

export type CouponType = "percent" | "fixed" | "shipping" | "freeship";
export interface PricingCoupon {
  code: string;
  type: CouponType;
  value: number;
  min: number;
}

export interface PricingPromotion {
  id: string;
  name: string;
  type: "percent" | "fixed" | "bogo" | "bxgy" | "threshold";
  value: number;
  products: string[];
  categories: string[];
  /** bxgy: buy N get M */
  buy?: number;
  get?: number;
  /** threshold: minimum subtotal */
  min?: number;
}

export interface PricingZone {
  id: string;
  name: string;
  fees: Record<string, number | null>;
  freeOver: number | null;
}

export interface PricingMethod {
  id: string;
  group: "delivery" | "pickup" | "collect";
  fee: number;
  freeOver: number | null;
}

export interface PricingRewards {
  isCustomer: boolean;
  usePoints: boolean;
  pointsBalance: number;
  useWallet: boolean;
  walletBalance: number;
}

export interface PricingInput {
  /** selected lines only */
  lines: PricingLine[];
  coupon?: PricingCoupon | null;
  promotions?: PricingPromotion[];
  /** null = delivery not chosen yet: shipping is null ("calculated at checkout") */
  method?: PricingMethod | null;
  zone?: PricingZone | null;
  /** the standard method, for the free-delivery progress bar */
  standard?: PricingMethod | null;
  rewards?: PricingRewards | null;
  settings?: Partial<PricingSettings>;
}

export interface PricingResult {
  totals: Totals;
  /** the coupon gave a discount or free delivery (it counts as used when the order is placed) */
  couponApplied: boolean;
  /** the method can't be used for this zone (fee null) */
  methodUnavailable: boolean;
}

const isPickupGroup = (g: PricingMethod["group"]) => g === "pickup" || g === "collect";

/** Free-delivery threshold for a method: the zone's threshold for standard delivery, else the method's own. */
export function freeOverFor(method: PricingMethod | null | undefined, zone: PricingZone | null | undefined): number | null {
  if (!method) return null;
  if (zone) return method.id === "standard" ? zone.freeOver : null;
  return method.freeOver;
}

/** Base fee before free-delivery rules: zone price, or the method's default without a zone. null = not offered. */
export function baseFee(method: PricingMethod, zone: PricingZone | null | undefined): number | null {
  if (isPickupGroup(method.group)) return 0;
  if (zone) return zone.fees[method.id] ?? null;
  return method.fee;
}

/** Delivery fee for an items net amount (delivery.js fee()). null = not offered in this zone. */
export function shippingFee(method: PricingMethod, zone: PricingZone | null | undefined, net: number): number | null {
  const base = baseFee(method, zone);
  if (base == null) return null;
  if (isPickupGroup(method.group)) return 0;
  if (net <= 0) return 0;
  const freeOver = freeOverFor(method, zone);
  if (freeOver != null && net >= freeOver) return 0;
  return base;
}

export function couponDiscount(coupon: PricingCoupon | null | undefined, subtotal: number): number {
  if (!coupon || subtotal < coupon.min || subtotal <= 0) return 0;
  if (coupon.type === "percent") return round2((subtotal * coupon.value) / 100);
  if (coupon.type === "fixed") return round2(Math.min(coupon.value, subtotal));
  return 0;
}

const promoMatches = (pr: PricingPromotion, line: PricingLine) =>
  pr.products.includes(line.productId) || pr.categories.includes(line.category);

/** Automatic promotions on the selected lines → [{ id, name, amount }] (amount > 0 only). */
export function promotionSavings(promotions: PricingPromotion[], lines: PricingLine[], subtotal: number): PromotionApplied[] {
  const out: PromotionApplied[] = [];
  for (const pr of promotions) {
    const matching = lines.filter((l) => promoMatches(pr, l));
    let amount = 0;
    if (pr.type === "percent") amount = matching.reduce((s, l) => s + l.unitPrice * l.qty, 0) * (pr.value / 100);
    if (pr.type === "fixed") amount = matching.reduce((s, l) => s + Math.min(pr.value, l.unitPrice) * l.qty, 0);
    if (pr.type === "bogo" || pr.type === "bxgy") {
      const buy = pr.type === "bogo" ? 1 : (pr.buy ?? 1);
      const get = pr.type === "bogo" ? Math.max(1, pr.value) : (pr.get ?? 1);
      amount = matching.reduce((s, l) => s + Math.floor(l.qty / (buy + get)) * get * l.unitPrice, 0);
    }
    if (pr.type === "threshold" && subtotal >= (pr.min ?? 0)) amount = pr.value;
    if (amount > 0) out.push({ id: pr.id, name: pr.name, amount: round2(amount) });
  }
  return out;
}

/** Points usable on an order (in RM): whole ringgit, up to maxRedeemRatio of the items net. */
export function pointsRedeemable(balance: number, itemsNet: number, s: PricingSettings): number {
  if (balance < s.minPointsToRedeem) return 0;
  return Math.max(0, Math.min(Math.floor(balance * s.pointValue), Math.floor(itemsNet * s.maxRedeemRatio)));
}

export function computeTotals(input: PricingInput): PricingResult {
  const s: PricingSettings = { ...PRICING_DEFAULTS, ...input.settings };
  const lines = input.lines;
  const lineTotal = (l: PricingLine) => l.unitPrice * l.qty;
  const subtotal = round2(lines.reduce((n, l) => n + lineTotal(l), 0));
  const itemCount = lines.reduce((n, l) => n + l.qty, 0);

  const coupon = input.coupon ?? null;
  const couponOk = !!coupon && subtotal > 0 && subtotal >= coupon.min;
  const discount = couponDiscount(coupon, subtotal);
  const freeShipCoupon = couponOk && (coupon!.type === "shipping" || coupon!.type === "freeship");
  const net = round2(subtotal - discount);

  const promotions = promotionSavings(input.promotions ?? [], lines, subtotal);
  const promoTotal = round2(promotions.reduce((n, p) => n + p.amount, 0));

  // delivery
  const zone = input.zone ?? null;
  let shipping: number | null = null;
  let shippingSaved = 0;
  let methodUnavailable = false;
  if (input.method) {
    const fee = shippingFee(input.method, zone, net);
    if (fee == null) {
      methodUnavailable = true;
      shipping = null;
    } else if (freeShipCoupon && fee > 0) {
      shipping = 0;
      shippingSaved = fee;
    } else {
      // like the prototype, only a free-delivery coupon shows the saved fee (struck through)
      shipping = fee;
    }
  }
  const freeOver = freeOverFor(input.standard ?? input.method ?? null, zone);
  const amountToFreeShipping = freeOver != null && net > 0 && net < freeOver ? round2(freeOver - net) : 0;

  const taxable = lines.filter((l) => s.taxableCategories.includes(l.category)).reduce((n, l) => n + lineTotal(l), 0);
  const sst = round2(taxable * s.taxRate);
  const weightHold = round2(lines.filter((l) => l.weighed).reduce((n, l) => n + lineTotal(l), 0) * s.weightHoldRate);

  const itemsNet = Math.max(0, round2(subtotal - discount - promoTotal));
  const r = input.rewards;
  const pointsAmount = r?.isCustomer && r.usePoints ? pointsRedeemable(r.pointsBalance, itemsNet, s) : 0;
  const beforeWallet = Math.max(0, round2(itemsNet + (shipping ?? 0) + sst - pointsAmount));
  const walletAmount = r?.isCustomer && r.useWallet ? round2(Math.min(Math.max(0, r.walletBalance), beforeWallet)) : 0;
  const total = round2(beforeWallet - walletAmount);

  return {
    couponApplied: couponOk && (discount > 0 || shippingSaved > 0 || freeShipCoupon),
    methodUnavailable,
    totals: {
      itemCount,
      subtotal,
      discount,
      promotions,
      promoTotal,
      shipping,
      shippingSaved: round2(shippingSaved),
      sst,
      taxRate: s.taxRate,
      pointsUsed: Math.round(pointsAmount / s.pointValue),
      pointsAmount,
      walletAmount,
      total,
      weightHold,
      pointsToEarn: Math.floor(total * s.pointsPerRinggit),
      freeOver,
      amountToFreeShipping,
      currency: "MYR",
    },
  };
}

// ---------------------------------------------------------------- coupons
export type CouponReason = "PROMO_NOT_FOUND" | "PROMO_INACTIVE" | "PROMO_NOT_STARTED" | "PROMO_EXPIRED" | "PROMO_USED_UP" | "PROMO_MIN_SPEND" | "PROMO_FIRST_ORDER";

export interface CouponCheckInput {
  coupon: {
    code: string;
    title?: string;
    type: CouponType;
    value: number;
    min: number;
    maxUses: number;
    perCustomer?: number;
    expiresAt?: string;
    startsAt?: string;
    active?: boolean;
    firstOrderOnly?: boolean;
  } | null | undefined;
  /** uses by this shopper so far */
  used: number;
  /** uses by everyone so far (checked against maxUses) */
  usedTotal?: number;
  subtotal: number;
  now: Date;
  /** customer has placed orders before (for first-order coupons) */
  hasOrdered?: boolean;
  /** skip the min-spend check (e.g. listing) */
  ignoreMinSpend?: boolean;
}

const dayEnd = (d: string) => new Date(d.length === 10 ? `${d}T23:59:59` : d);
const dayStart = (d: string) => new Date(d.length === 10 ? `${d}T00:00:00` : d);

/** Why a coupon can't be used (prototype couponBlock + min spend), or null when it can. */
export function couponProblem(input: CouponCheckInput): { reason: CouponReason; message: string } | null {
  const c = input.coupon;
  if (!c) return { reason: "PROMO_NOT_FOUND", message: "That promo code is not valid." };
  if (c.active === false) return { reason: "PROMO_INACTIVE", message: `${c.code} is not available right now.` };
  if (c.startsAt && input.now < dayStart(c.startsAt)) return { reason: "PROMO_NOT_STARTED", message: `${c.code} starts on ${c.startsAt.slice(0, 10)}.` };
  if (c.expiresAt && input.now > dayEnd(c.expiresAt)) return { reason: "PROMO_EXPIRED", message: `${c.code} expired on ${c.expiresAt.slice(0, 10)}.` };
  // maxUses = total limit across all customers; perCustomer = this shopper's limit (falls back to maxUses)
  if (input.usedTotal != null && c.maxUses != null && input.usedTotal >= c.maxUses)
    return { reason: "PROMO_USED_UP", message: `${c.code} has been fully redeemed — no uses left.` };
  const max = c.perCustomer ?? c.maxUses ?? Infinity;
  if (input.used >= max) return { reason: "PROMO_USED_UP", message: `You have used ${c.code} ${input.used}/${max} times — no uses left.` };
  if (c.firstOrderOnly && input.hasOrdered) return { reason: "PROMO_FIRST_ORDER", message: `${c.code} is for your first order only.` };
  if (!input.ignoreMinSpend && input.subtotal < c.min)
    return { reason: "PROMO_MIN_SPEND", message: `Add RM${(c.min - input.subtotal).toFixed(2)} more to use ${c.code}.` };
  return null;
}

export function couponState(input: CouponCheckInput): "active" | "used" | "expired" | "upcoming" {
  const p = couponProblem({ ...input, ignoreMinSpend: true });
  if (!p) return "active";
  if (p.reason === "PROMO_EXPIRED" || p.reason === "PROMO_INACTIVE") return "expired";
  if (p.reason === "PROMO_NOT_STARTED") return "upcoming";
  return "used";
}

// ---------------------------------------------------------------- payment rules
export function codAllowed(total: number, fulfilment: "delivery" | "pickup", max = PRICING_DEFAULTS.codMax): { ok: boolean; reason?: string } {
  if (fulfilment !== "delivery") return { ok: false, reason: "Not for Self Pickup" };
  if (total > max) return { ok: false, reason: `Up to RM${max.toFixed(2)} only` };
  return { ok: true };
}

/** Largest quantity a line can have: stock, capped at 10 per line. */
export const maxQtyFor = (stock: number | undefined, cap = PRICING_DEFAULTS.maxQtyPerLine) => Math.max(0, Math.min(stock ?? 0, cap));
