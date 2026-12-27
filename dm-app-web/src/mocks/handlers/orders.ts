/* Mock handlers: orders.mine, orders.get, orders.reorder, orders.cancel, orders.receipt (customer side).
 * Orders live in shared.ts (OrderRecord); a customer only sees their own (others → 404). */
import type { RequestHandler } from "msw";
import type { CustomerOrderStatus, Order, OrderItem, OrderSummary } from "@/api/types";
import { defineSlice, nextId, nowIso, persist } from "../db";
import { body, cartKey, conflict, invalid, notFound, ok, paged, query, requireCustomer, route } from "../http";
import { findProduct, orders, products, users, type OrderRecord } from "../shared";
import { points } from "../shared-commerce";
import { addLinesToCart } from "./cart";
import { addWalletEntry } from "./loyalty";
import { pushNotification } from "./notifications";

export const CUSTOMER_CAN_CANCEL: Order["status"][] = ["ordered", "confirmed"];
export const CANCEL_REASONS = ["Ordered by mistake", "Want to change items or size", "Delivery time doesn't suit me", "Found a better price", "Other"];

const STATUS_LABEL: Record<Order["status"], string> = {
  ordered: "Order placed", confirmed: "Confirmed", packed: "Packed", in_transit: "Out for delivery", delivered: "Delivered", canceled: "Canceled",
};

/** Customer-facing status (the prototype's DM.store.customerStatus). */
export function customerStatusOf(o: Pick<Order, "status" | "payment">): CustomerOrderStatus {
  if (o.status === "canceled") return "canceled";
  if (o.status === "delivered") return "delivered";
  if (o.status === "in_transit") return "shipping";
  if (["unpaid", "pending", "failed"].includes(o.payment.status)) return "unpaid";
  return "processing";
}

export const deliveredAt = (o: Order) => [...(o.history ?? [])].reverse().find((h) => h.status === "delivered")?.at ?? null;

export function orderView(o: OrderRecord): Order {
  const rest: Partial<OrderRecord> = { ...o };
  delete rest.customerId;
  delete rest.cartId;
  delete rest.paymentRef;
  return {
    ...(rest as Order),
    statusLabel: STATUS_LABEL[o.status],
    customerStatus: customerStatusOf(o),
    canCancel: CUSTOMER_CAN_CANCEL.includes(o.status),
    notes: [], // staff notes are internal
  };
}

function summaryView(o: OrderRecord): OrderSummary & { deliveredAt: string | null } {
  return {
    id: o.id,
    status: o.status,
    customerStatus: customerStatusOf(o),
    createdAt: o.createdAt,
    total: o.finalTotal ?? o.totals.total,
    itemCount: o.items.reduce((n, i) => n + i.qty, 0),
    firstItem: o.items[0] ? { name: o.items[0].name, image: o.items[0].image ?? null } : undefined,
    paymentStatus: o.payment.status,
    fulfilment: { type: o.fulfilment.type, method: o.fulfilment.method, date: o.fulfilment.date ?? null, slot: o.fulfilment.slot ?? null },
    deliveredAt: deliveredAt(o),
  };
}

/* ---- a recently delivered demo order for John, so weights, substitutions, e-Invoice and claims can be tried ---- */
export const DEMO_ORDER_ID = "DM-777701";
const demoOrderSeeded = defineSlice<boolean>("orders.demo", () => {
  if (orders().some((o) => o.id === DEMO_ORDER_ID)) return true;
  const u = users().find((x) => x.id === "usr_1001");
  const pick = (slug: string) => products().find((p) => p.id === slug) ?? products()[0];
  const created = new Date(Date.now() - 1.5 * 864e5).toISOString();
  const delivered = new Date(Date.now() - 0.8 * 864e5).toISOString();
  const mkItem = (slug: string, qty: number): OrderItem => {
    const p = pick(slug);
    const v = p.variants[0];
    return { productId: p.id, name: p.name, image: p.images?.[0] ?? null, variant: v.label, cut: null, addons: [], qty, unitPrice: v.price, unitExtra: 0, lineTotal: Math.round(v.price * qty * 100) / 100, weighed: !!v.grams, estGrams: v.grams ? v.grams * qty : null, substitution: "similar", outcome: "as-ordered" };
  };
  const a = mkItem("seven-star-grouper", 1);
  const b = mkItem("tiger-prawns", 2);
  const c = mkItem("salmon-fillet", 1);
  if (a.estGrams) {
    a.actualGrams = Math.round(a.estGrams * 0.92);
    a.finalTotal = Math.round(a.lineTotal * 0.92 * 100) / 100;
  }
  b.outcome = "substituted";
  b.substituteName = "Sea Prawns (similar size)";
  b.finalTotal = b.lineTotal;
  c.finalTotal = c.lineTotal;
  const items = [a, b, c];
  const subtotal = Math.round(items.reduce((s, i) => s + i.lineTotal, 0) * 100) / 100;
  const total = subtotal; // free delivery over RM168
  const diff = Math.round(((a.finalTotal ?? a.lineTotal) - a.lineTotal) * 100) / 100;
  const at = (h: number) => new Date(new Date(created).getTime() + h * 3600e3).toISOString();
  const record: OrderRecord = {
    id: DEMO_ORDER_ID,
    customerId: "usr_1001",
    status: "delivered",
    payment: { status: "partially_refunded", method: "iPay88 · Credit / Debit Card", paidAt: created },
    paymentMethod: { type: "card", card: "Visa •••• 4242" },
    createdAt: created,
    items,
    totals: { itemCount: 4, subtotal, discount: 0, promotions: [], promoTotal: 0, shipping: 0, shippingSaved: 12, sst: 0, taxRate: 0, pointsUsed: 0, pointsAmount: 0, walletAmount: 0, total, weightHold: Math.round(a.lineTotal * 0.1 * 100) / 100, pointsToEarn: Math.floor(total), currency: "MYR" },
    coupon: null,
    fulfilment: { type: "delivery", method: "scheduled", date: delivered.slice(0, 10), slot: "Morning (9 am – 1 pm)", address: { id: "home", label: "My Home", fullName: u?.name ?? "John Daily", phone: u?.phone ?? "0102486720", line1: "D10, Daily Residences", line2: "Jalan Sri Daily 1", city: "Kuala Lumpur", state: "Kuala Lumpur", postcode: "50480", preferred: true, zone: { id: "A", name: "KL City Centre" } }, zone: { id: "A", name: "KL City Centre" }, handling: [], note: "Leave with the guard" },
    contact: { fullName: u?.name ?? "John Daily", email: u?.email ?? "", phone: u?.phone ?? "" },
    tracking: { number: "DMX00777701", carrier: "DailyMarket Fleet", driver: { name: "Ahmad Faizal", phone: "012-338 4471", vehicle: "Van · VKL 4821" } },
    canCancel: false,
    hold: Math.round(a.lineTotal * 0.1 * 100) / 100,
    holdReleased: true,
    pointsToEarn: Math.floor(total + diff),
    pointsCredited: Math.floor(total + diff),
    einvoice: { name: "John Daily", tin: "IG12345678090", email: u?.email ?? "", status: "issued", uin: "LHDN-1795777701", issuedAt: delivered },
    adjustments: [{ at: at(10), amount: diff, by: "Kumar S.", note: "Weighed / items changed: refund", charged: 0 }],
    refunds: diff < 0 ? [{ id: "RF-777701", amount: -diff, to: "original", reason: "Weight / item adjustment", at: at(10), status: "completed" }] : [],
    notes: [],
    history: [
      { status: "ordered", at: created, by: "customer" },
      { status: "confirmed", at: at(1), by: "staff" },
      { status: "packed", at: at(10), by: "staff" },
      { status: "in_transit", at: at(12), by: "staff" },
      { status: "delivered", at: delivered, by: "staff" },
    ],
    consent: { pdpa: true, marketing: false },
    finalTotal: Math.round((total + diff) * 100) / 100,
  };
  orders().push(record);
  persist();
  return true;
});

/** The customer's own order, or null (another customer's order is "not found", never "forbidden"). */
export function ownOrder(customerId: string, id: string): OrderRecord | null {
  demoOrderSeeded();
  return orders().find((o) => o.id === id && o.customerId === customerId) ?? null;
}

const esc = (s: unknown) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!);
const rm = (n: number | null | undefined) => `RM${(n ?? 0).toFixed(2)}`;

function receiptHtml(o: OrderRecord): string {
  const t = o.totals;
  const row = (k: string, v: string, strong = false) => `<tr${strong ? ' class="b"' : ""}><td>${esc(k)}</td><td class="r">${esc(v)}</td></tr>`;
  const addr = o.fulfilment.address;
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Receipt ${esc(o.id)} | DailyMarket</title>
<style>body{font:14px/1.5 system-ui,sans-serif;max-width:640px;margin:24px auto;padding:0 16px;color:#1c1917}h1{font-size:20px;margin:0}
table{width:100%;border-collapse:collapse;margin-top:12px}td,th{padding:6px 4px;border-bottom:1px solid #e7e5e4;text-align:left;vertical-align:top}.r{text-align:right}.b td{font-weight:700}
.muted{color:#78716c;font-size:12px}button{margin-top:16px;padding:8px 16px;border-radius:8px;border:0;background:#098080;color:#fff;font-weight:600;cursor:pointer}@media print{button{display:none}}</style></head><body>
<h1>DailyMarket Sdn Bhd</h1><p class="muted">SST No. W10-1808-32000123 · D-G-08, 10 Ara Damansara, 47301 Petaling Jaya · hello@dailymarket.com.my</p>
<h2 style="font-size:16px">Receipt / tax invoice ${esc(o.id)}</h2>
<p class="muted">Ordered ${esc(new Date(o.createdAt).toLocaleString("en-MY", { timeZone: "Asia/Kuala_Lumpur" }))} · ${esc(o.payment.method)} · ${esc(o.payment.status)}</p>
<p>${esc(o.contact.fullName)}${addr ? `<br>${esc([addr.line1, addr.line2, addr.postcode, addr.city, addr.state].filter(Boolean).join(", "))}` : ""}</p>
<table><thead><tr><th>Item</th><th class="r">Qty</th><th class="r">Amount</th></tr></thead><tbody>
${o.items.map((i) => `<tr><td>${esc(i.name)}<div class="muted">${esc(i.variant)}${i.cut ? ` · ${esc(i.cut)}` : ""}${i.actualGrams ? ` · weighed ${i.actualGrams} g` : ""}${i.outcome === "substituted" ? ` · replaced with ${esc(i.substituteName)}` : i.outcome === "unavailable" ? " · unavailable, refunded" : ""}</div></td><td class="r">${i.qty}</td><td class="r">${rm(i.finalTotal ?? i.lineTotal)}</td></tr>`).join("")}
</tbody></table><table>
${row("Subtotal", rm(t.subtotal))}${t.discount ? row(`Discount${o.coupon ? ` (${o.coupon})` : ""}`, `−${rm(t.discount)}`) : ""}${t.promoTotal ? row("Automatic savings", `−${rm(t.promoTotal)}`) : ""}
${row("Delivery", t.shipping ? rm(t.shipping) : "Free")}${t.sst ? row(`SST ${Math.round((t.taxRate ?? 0.05) * 100)}%`, rm(t.sst)) : ""}${t.pointsAmount ? row(`Points (${t.pointsUsed})`, `−${rm(t.pointsAmount)}`) : ""}${t.walletAmount ? row("Wallet", `−${rm(t.walletAmount)}`) : ""}
${row("Total", rm(t.total), true)}${o.finalTotal != null && o.finalTotal !== t.total ? row("Final after weighing", rm(o.finalTotal), true) : ""}
${(o.refunds ?? []).map((r) => row(`Refund ${r.id}`, `−${rm(r.amount)}`)).join("")}
</table>${o.einvoice?.status === "issued" ? `<p class="muted">e-Invoice ${esc(o.einvoice.uin)} issued to ${esc(o.einvoice.name)} (TIN ${esc(o.einvoice.tin)}).</p>` : ""}
<p class="muted">Thank you for shopping with DailyMarket. Fresh food can't be returned, but report any problem within 3 days of delivery from My Orders.</p>
<button onclick="window.print()">Print</button></body></html>`;
}

export const handlers: RequestHandler[] = [
  route("orders.mine", ({ request }) => {
    const u = requireCustomer(request);
    demoOrderSeeded();
    const status = query(request).get("status");
    const mine = orders().filter((o) => o.customerId === u.id).sort((a, b) => b.createdAt.localeCompare(a.createdAt));
    const counts: Record<string, number> = { all: mine.length, unpaid: 0, processing: 0, shipping: 0, delivered: 0, canceled: 0 };
    mine.forEach((o) => (counts[customerStatusOf(o)] += 1));
    const list = status && status !== "all" ? mine.filter((o) => customerStatusOf(o) === status) : mine;
    return paged(request, list.map(summaryView), { counts });
  }),

  route("orders.get", ({ request, params }) => {
    const u = requireCustomer(request);
    const o = ownOrder(u.id, String(params.id));
    return o ? ok(orderView(o)) : notFound("Order", params.id);
  }),

  route("orders.cancel", async ({ request, params }) => {
    const u = requireCustomer(request);
    const o = ownOrder(u.id, String(params.id));
    if (!o) return notFound("Order", params.id);
    const b = await body<{ reason?: string; note?: string }>(request);
    const reason = String(b.reason ?? "").trim();
    if (!reason) return invalid({ reason: "Tell us why you're canceling" });
    if (!CUSTOMER_CAN_CANCEL.includes(o.status)) return conflict("CANNOT_CANCEL", "This order is already packed, so it can't be canceled online. Please contact us.");
    const now = nowIso();
    const note = [reason, String(b.note ?? "").trim()].filter(Boolean).join(": ");
    o.status = "canceled";
    o.canCancel = false;
    o.history = [...(o.history ?? []), { status: "canceled", at: now, by: "customer", note }];
    const t = o.totals;
    let refund: { status: "pending"; amount: number; method: string; requestedAt: string } | null = null;
    if (o.payment.status === "paid") {
      const amount = Math.round(t.total * 100) / 100;
      refund = { status: "pending", amount, method: "Original payment method", requestedAt: now };
      o.refunds = [...(o.refunds ?? []), { id: `RF-${nextId("refund", 500100)}`, amount, to: "original", reason: "Order canceled", at: now, status: "processing" }];
      o.payment = { ...o.payment, status: "refunded" };
    } else if (o.payment.status !== "refunded") {
      o.payment = { ...o.payment, status: o.payment.status === "cod_due" ? "unpaid" : o.payment.status };
    }
    // wallet credit and points used on the order come back; pending points from it are dropped
    if (t.walletAmount > 0) addWalletEntry(u.id, t.walletAmount, `Returned from canceled order ${o.id}`, o.id);
    const ledger = (points()[u.id] ??= []);
    if (t.pointsUsed > 0) ledger.push({ id: `p${nextId("points", 100)}`, at: now, amount: t.pointsUsed, reason: `Points returned from canceled order ${o.id}`, ref: o.id, status: "available" });
    points()[u.id] = ledger.filter((e) => !(e.ref === o.id && e.status === "pending"));
    o.pointsToEarn = 0;
    pushNotification(u.id, { type: "order", title: "Order canceled", body: refund ? `Order ${o.id} was canceled. Your refund of RM${refund.amount.toFixed(2)} is on its way (3–7 working days).` : `Order ${o.id} was canceled.`, link: `/account/orders/${o.id}`, orderId: o.id });
    persist();
    return ok({
      order: orderView(o),
      refund,
      message: refund ? `Order ${o.id} canceled. Your refund of RM${refund.amount.toFixed(2)} is on its way (3–7 working days).` : `Order ${o.id} canceled.`,
    });
  }),

  route("orders.reorder", ({ request, params }) => {
    const u = requireCustomer(request);
    const o = ownOrder(u.id, String(params.id));
    if (!o) return notFound("Order", params.id);
    const lines: Parameters<typeof addLinesToCart>[1] = [];
    const skipped: { productId: string; name: string; reason: "OUT_OF_STOCK" | "UNAVAILABLE" }[] = [];
    for (const i of o.items) {
      const p = findProduct(i.productId);
      if (!p || (p.status && p.status !== "active")) {
        skipped.push({ productId: i.productId, name: i.name, reason: "UNAVAILABLE" });
        continue;
      }
      const v = p.variants.find((x) => x.label === i.variant) ?? p.variants[0];
      if (!v || (v.stock ?? 0) <= 0) {
        skipped.push({ productId: i.productId, name: i.name, reason: "OUT_OF_STOCK" });
        continue;
      }
      lines.push({ productId: p.id, variantId: v.id, qty: Math.min(i.qty, v.stock ?? i.qty), cut: i.cut ?? null, addons: i.addons ?? [] });
    }
    if (!lines.length) return conflict("OUT_OF_STOCK", "Sorry, none of these items are in stock right now.");
    const cart = addLinesToCart(cartKey(request) ?? `c-${u.id}`, lines);
    return ok({ added: lines.length, skipped, cartId: cart.id });
  }),

  route("orders.receipt", ({ request, params }) => {
    const u = requireCustomer(request);
    const o = ownOrder(u.id, String(params.id));
    if (!o) return notFound("Order", params.id);
    const url = URL.createObjectURL(new Blob([receiptHtml(o)], { type: "text/html" }));
    return ok({ url, expiresAt: new Date(Date.now() + 3600e3).toISOString() });
  }),
];
