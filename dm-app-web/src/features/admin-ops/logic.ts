/*
 * Pure back-office rules shared by the admin pages and the mock API (mocks/handlers/admin-*.ts), mirroring the
 * Spring Boot backend: OrderStateMachine, AdjustmentCalculator, ReportService.csv and the lagging thresholds.
 */
import type { Order, OrderStatus, PaymentType } from "@/api/types";
import { roundRM } from "@/lib/format";

// ------------------------------------------------------------------ order life cycle

export const ORDER_FLOW: OrderStatus[] = ["ordered", "confirmed", "packed", "in_transit", "delivered"];
export const ORDER_STATUSES: OrderStatus[] = [...ORDER_FLOW, "canceled"];

/** Stage names as the prototype's ops board shows them (DM.store.stages). */
export const ORDER_STATUS_LABEL: Record<OrderStatus, string> = {
  ordered: "Ordered",
  confirmed: "Confirmed",
  packed: "Packed",
  in_transit: "Out for delivery",
  delivered: "Delivered",
  canceled: "Canceled",
};

/** ordered → confirmed → packed → in_transit → delivered; staff may cancel up to packed. */
const NEXT: Record<OrderStatus, OrderStatus[]> = {
  ordered: ["confirmed", "canceled"],
  confirmed: ["packed", "canceled"],
  packed: ["in_transit", "canceled"],
  in_transit: ["delivered"],
  delivered: [],
  canceled: [],
};

export const nextStatuses = (from: OrderStatus): OrderStatus[] => NEXT[from] ?? [];
export const canMove = (from: OrderStatus, to: OrderStatus): boolean => nextStatuses(from).includes(to);
/** Packing adjustments are allowed until the order leaves the store. */
export const canAdjust = (s: OrderStatus): boolean => s === "ordered" || s === "confirmed" || s === "packed";
export const isFinal = (s: OrderStatus): boolean => s === "delivered" || s === "canceled";

/** Hours in a stage before an order is "lagging" (prototype store.js STAGES.lagAfterHours). */
export const LAGGING_HOURS: Partial<Record<OrderStatus, number>> = { ordered: 2, confirmed: 12, packed: 6, in_transit: 8 };

export function hoursSince(iso: string | null | undefined, now = Date.now()): number {
  if (!iso) return 0;
  return Math.max(0, (now - new Date(iso).getTime()) / 3600e3);
}

export function isLagging(status: OrderStatus, hoursInStage: number): boolean {
  const limit = LAGGING_HOURS[status];
  return limit != null && hoursInStage > limit;
}

/** "25 min", "5 h", "3 d" like the prototype's ops board. */
export function ageText(hours: number): string {
  if (hours < 1) return `${Math.max(1, Math.round(hours * 60))} min`;
  if (hours < 48) return `${Math.round(hours)} h`;
  return `${Math.round(hours / 24)} d`;
}

// ------------------------------------------------------------------ payments and refunds

const PAID_STATES = ["paid", "partially_refunded", "refunded"];

/**
 * What the customer actually paid: the checkout total, or the final total when packing added a charge
 * (COD only counts once collected, i.e. marked paid). Adjustment refunds are in `refunds`, so they are not
 * subtracted here.
 */
export function paidAmount(o: PaidView): number {
  if (!PAID_STATES.includes(o.payment.status)) return 0;
  const final = o.finalTotal ?? o.totals.total;
  // cash on delivery: the driver collected the final amount
  return roundRM(o.paymentMethod?.type === "cod" ? final : Math.max(o.totals.total, final));
}

type PaidView = Pick<Order, "payment" | "totals" | "finalTotal"> & { paymentMethod?: Order["paymentMethod"] };

export const refundedAmount = (o: Pick<Order, "refunds">): number => roundRM((o.refunds ?? []).reduce((s, r) => s + r.amount, 0));

/**
 * Staff refunds (order page, problem reports) can't exceed the order's final total (or total) minus earlier
 * refunds (prototype commerce-ext refundOrder; 422 OVER_REFUND).
 */
export const refundableAmount = (o: Pick<Order, "totals" | "finalTotal" | "refunds">): number =>
  Math.max(0, roundRM((o.finalTotal || o.totals.total) - refundedAmount(o)));

/** What is still to give back when a paid order is canceled (nothing for unpaid / cash-on-delivery orders). */
export const paidLeft = (o: PaidView & Pick<Order, "refunds">): number => Math.max(0, roundRM(paidAmount(o) - refundedAmount(o)));

// ------------------------------------------------------------------ packing adjustments

export type Outcome = "as-ordered" | "substituted" | "unavailable";

export interface AdjustLine {
  index: number;
  name: string;
  lineTotal: number;
  /** current final amount after an earlier adjustment; null/undefined until packed */
  currentFinal?: number | null;
  weighed: boolean;
  estGrams?: number | null;
}

export interface AdjustRequestItem {
  index: number;
  actualGrams?: number | null;
  outcome: Outcome;
  substituteName?: string | null;
}

export interface LineChange {
  index: number;
  outcome: Outcome;
  actualGrams: number | null;
  substituteName: string | null;
  finalLineTotal: number;
  delta: number;
  note: string;
}

export type Settlement = "refund" | "charge" | "cod_amount" | "none";

export interface AdjustmentResult {
  changes: LineChange[];
  previousDue: number;
  finalTotal: number;
  difference: number;
  settlement: Settlement;
  chargedFromHold: number;
}

export class AdjustError extends Error {
  constructor(readonly field: string, message: string) {
    super(message);
  }
}

/**
 * The backend's AdjustmentCalculator:
 * - weighed line: final = lineTotal × actualGrams / estGrams (480 g of a 500 g RM45.00 line = RM43.20);
 * - unavailable: 0; substituted / as ordered (fixed size): the line total; an unnamed substitute is "Similar item";
 * - finalTotal = total + Σ(current line amount − line total), never below 0;
 * - difference = finalTotal − previous amount due; settlement: COD → cod_amount, else refund (−) / charge (+) / none.
 */
export function computeAdjustment(
  lines: AdjustLine[],
  requested: AdjustRequestItem[],
  opts: { total: number; previousDue: number; weightHold?: number | null; method?: PaymentType | null },
): AdjustmentResult {
  const byIndex = new Map(lines.map((l) => [l.index, l]));
  const newCurrent = new Map<number, number>();
  const seen = new Set<number>();
  const changes: LineChange[] = [];

  requested.forEach((r, i) => {
    const line = byIndex.get(r.index);
    if (!line) throw new AdjustError(`items[${i}].index`, `This order has no item ${r.index}`);
    if (seen.has(r.index)) throw new AdjustError(`items[${i}].index`, `Item ${r.index} is listed twice`);
    seen.add(r.index);
    // prototype: a substitution without a name is recorded as "Similar item"
    const substitute = r.outcome === "substituted" ? r.substituteName?.trim() || "Similar item" : null;
    const grams = r.actualGrams == null || Number.isNaN(r.actualGrams) ? null : r.actualGrams;
    if (grams != null && grams < 0) throw new AdjustError(`items[${i}].actualGrams`, "Weight can't be negative");
    let fin: number;
    let note: string;
    if (r.outcome === "unavailable") {
      fin = 0;
      note = `${line.name} unavailable: not charged`;
    } else if (line.weighed && grams != null) {
      if (!line.estGrams || line.estGrams <= 0) throw new AdjustError(`items[${i}].actualGrams`, "This item has no estimated weight");
      fin = roundRM((line.lineTotal * grams) / line.estGrams);
      note = `${r.outcome === "substituted" ? `Substituted with ${substitute}, weighed ` : "Weighed "}${grams} g`;
    } else {
      fin = roundRM(line.lineTotal);
      note = r.outcome === "substituted" ? `Substituted with ${substitute}` : `${line.name} packed as ordered`;
    }
    const current = line.currentFinal ?? line.lineTotal;
    newCurrent.set(line.index, fin);
    changes.push({
      index: line.index, outcome: r.outcome, actualGrams: grams, substituteName: r.outcome === "substituted" ? substitute : null,
      finalLineTotal: fin, delta: roundRM(fin - current), note,
    });
  });

  const sumDelta = lines.reduce((s, l) => s + ((newCurrent.get(l.index) ?? l.currentFinal ?? l.lineTotal) - l.lineTotal), 0);
  const finalTotal = Math.max(0, roundRM(opts.total + sumDelta));
  const difference = roundRM(finalTotal - opts.previousDue);
  const settlement: Settlement = difference === 0 ? "none" : opts.method === "cod" ? "cod_amount" : difference < 0 ? "refund" : "charge";
  // paid online (FPX, card, e-wallet): extra weight is taken from the 10% hold, up to the hold
  const chargedFromHold = opts.method !== "cod" && difference > 0 ? Math.min(difference, opts.weightHold ?? 0) : 0;
  return { changes, previousDue: roundRM(opts.previousDue), finalTotal, difference, settlement, chargedFromHold: roundRM(chargedFromHold) };
}

/** The adjustment inputs for an order (lines in order, previous amount due, hold, payment type). */
export function adjustInputs(o: Pick<Order, "items" | "totals" | "finalTotal" | "hold" | "paymentMethod">) {
  return {
    lines: o.items.map((it, index): AdjustLine => ({
      index, name: it.name.split("|")[0].trim(), lineTotal: it.lineTotal, currentFinal: it.finalTotal ?? null, weighed: !!it.weighed, estGrams: it.estGrams ?? null,
    })),
    opts: { total: o.totals.total, previousDue: o.finalTotal ?? o.totals.total, weightHold: o.hold ?? o.totals.weightHold ?? 0, method: o.paymentMethod?.type ?? null },
  };
}

// ------------------------------------------------------------------ CSV

/** RFC 4180 quoting; neutralises spreadsheet formulas (=, +, -, @) like ReportService.csv. */
export function csvCell(v: unknown): string {
  if (v == null) return "";
  let s = String(v);
  if (s && "=+-@".includes(s[0]) && !/^-?[0-9.]+$/.test(s)) s = `'${s}`;
  return /[",\n']/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
}

export function toCsv(header: string[], rows: unknown[][]): string {
  return [header, ...rows].map((r) => r.map(csvCell).join(",")).join("\n") + "\n";
}

// ------------------------------------------------------------------ staff permissions (prototype commerce-ext PERMISSIONS / ROLES)

export const PERMISSIONS: { id: string; label: string }[] = [
  { id: "orders", label: "Orders: view, move stages, adjust, refund" },
  { id: "catalog", label: "Products, categories, options, inventory" },
  { id: "marketing", label: "Coupons, promotions, banners" },
  { id: "customers", label: "Customers, wallet credit, reviews" },
  { id: "reports", label: "Reports & exports" },
  { id: "settings", label: "Delivery, content, staff, API settings" },
];

export const DEFAULT_ROLES: { id: string; label: string; permissions: string[]; locked: boolean }[] = [
  { id: "owner", label: "Owner", permissions: ["*"], locked: true },
  { id: "manager", label: "Store manager", permissions: ["orders", "catalog", "marketing", "customers", "reports"], locked: false },
  { id: "packer", label: "Packer", permissions: ["orders"], locked: false },
  { id: "support", label: "Customer service", permissions: ["orders", "customers"], locked: false },
  { id: "marketing", label: "Marketing", permissions: ["marketing", "reports"], locked: false },
];

/**
 * The finer permission keys other back-office endpoints check (requireAdmin "products", "inventory"…), granted
 * by the prototype permission that covers them: catalog → products + inventory, customers → reviews, settings → content.
 */
const PERMISSION_ALIASES: Record<string, string[]> = { catalog: ["products", "inventory"], customers: ["reviews"], settings: ["content"] };

/** A role's permissions as stored on the staff user (prototype keys plus their aliases). */
export function expandPermissions(perms: string[]): string[] {
  if (perms.includes("*")) return ["*"];
  return Array.from(new Set(perms.flatMap((p) => [p, ...(PERMISSION_ALIASES[p] ?? [])])));
}

// ------------------------------------------------------------------ drivers and notifications

/** Demo fleet until the driver app API exists (prototype DM.store.drivers). */
export const DRIVERS = [
  { id: "drv_1", name: "Ahmad Faizal", phone: "012-338 4471", vehicle: "Van · VKL 4821" },
  { id: "drv_2", name: "Lee Wei Ming", phone: "016-902 1153", vehicle: "Van · WXA 7310" },
  { id: "drv_3", name: "Suresh Kumar", phone: "017-445 8826", vehicle: "Motorcycle · BNM 552" },
];

export type NotificationType = "order" | "promo" | "stock" | "wallet" | "review";

export const NOTIFICATION_TEMPLATES: { id: string; type: NotificationType; label: string; title: string; body: string }[] = [
  { id: "order.out_for_delivery", type: "order", label: "Order out for delivery", title: "Out for delivery", body: "Order {orderId} is on the way with {driver}." },
  { id: "order.delivered", type: "order", label: "Order delivered", title: "Delivered", body: "Order {orderId} was delivered. Rate your items!" },
  { id: "order.delayed", type: "order", label: "Order delayed", title: "Your order is running late", body: "Sorry, order {orderId} is delayed. We'll update you soon." },
  { id: "promo.flash_sale", type: "promo", label: "Flash sale", title: "Flash sale: {title}", body: "{text}" },
  { id: "stock.back_in_stock", type: "stock", label: "Back in stock", title: "Back in stock", body: "{product} is back in stock. Get it while it's fresh!" },
  { id: "wallet.credit", type: "wallet", label: "Wallet credit", title: "Store credit added", body: "{amount} was added to your DailyMarket wallet." },
  { id: "custom", type: "promo", label: "Custom message", title: "{title}", body: "{text}" },
];

/** Fills {placeholders}; unknown ones stay visible so staff notice them in the preview. */
export function fillTemplate(text: string, data: Record<string, string>): string {
  return text.replace(/\{(\w+)\}/g, (m, k: string) => (data[k]?.trim() ? data[k].trim() : m));
}

export const templateFields = (id: string): string[] => {
  const t = NOTIFICATION_TEMPLATES.find((x) => x.id === id);
  if (!t) return [];
  return Array.from(new Set([...`${t.title} ${t.body}`.matchAll(/\{(\w+)\}/g)].map((m) => m[1])));
};
