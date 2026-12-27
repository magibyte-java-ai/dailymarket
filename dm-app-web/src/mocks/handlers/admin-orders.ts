/* Mock handlers: admin.dashboard, admin.orders.* (incl. refund, driver, shipment, bulkStatus), admin.reports.*. */
import { HttpResponse, type RequestHandler } from "msw";
import type { OrderStatus, Tracking } from "@/api/types";
import {
  AdjustError, DRIVERS, LAGGING_HOURS, ORDER_STATUSES, ORDER_STATUS_LABEL, adjustInputs, canAdjust, canMove, computeAdjustment, hoursSince,
  isLagging, paidLeft, refundableAmount, toCsv, type AdjustRequestItem, type Outcome,
} from "@/features/admin-ops/logic";
import type { AdminOrder, AdminOrderRow, BulkResult, Dashboard, SalesReport, ShipmentInfo, ShipmentStatus } from "@/features/admin-ops/types";
import { formatRM, roundRM } from "@/lib/format";
import { defineSlice, nowIso, persist } from "../db";
import { body, conflict, created, invalid, notFound, ok, paged, query, requireAdmin, route, rule } from "../http";
import { orders, products, users, type MockUser, type OrderRecord } from "../shared";
import { coupons } from "../shared-commerce";
import { customerNotesFor, ensureClaimDemo, idempotent, issueRefund, recordAudit } from "./admin-people";
import { claims } from "./care";

// ------------------------------------------------------------------ helpers

const KL_OFFSET = 8 * 3600e3;
/** "YYYY-MM-DD" in Asia/Kuala_Lumpur (UTC+8, no DST). */
const klDate = (iso: string | number | Date) => new Date(new Date(iso).getTime() + KL_OFFSET).toISOString().slice(0, 10);

const statusChangedAt = (o: OrderRecord) => o.history?.at(-1)?.at ?? o.createdAt;

const shipments = defineSlice<Record<string, ShipmentInfo>>("adminShipments", () => ({}));

/** One-time demo data the admin screens need but the shared seed lacks (an e-Invoice request). */
const demo = defineSlice<{ patched: boolean }>("adminOpsDemo", () => ({ patched: false }));
function ensureDemo() {
  if (demo().patched) return;
  const o = orders().find((x) => x.id === "DM-888805");
  if (o && !o.einvoice) {
    o.einvoice = { name: "Aina Trading Sdn Bhd", tin: "C2345678901", idNo: "202301012345", email: "accounts@ainatrading.com.my", address: "12 Jalan Ampang, 50450 Kuala Lumpur", status: "requested", uin: null, issuedAt: null };
  }
  demo().patched = true;
  persist();
}

function findOrder(id: unknown): OrderRecord {
  const o = orders().find((x) => x.id === id);
  if (!o) throw notFound("order", id);
  return o;
}

function customerStatusFor(o: OrderRecord): OrderRecord["customerStatus"] {
  if (o.status === "canceled") return "canceled";
  if (o.status === "delivered") return "delivered";
  if (o.status === "in_transit") return "shipping";
  if (["unpaid", "failed", "pending"].includes(o.payment.status) && o.paymentMethod?.type !== "cod") return "unpaid";
  return "processing";
}

const statusLabel = (o: OrderRecord) => (o.status === "in_transit" && o.fulfilment.type === "pickup" ? "Ready for pickup" : ORDER_STATUS_LABEL[o.status]);

function row(o: OrderRecord, now: number): AdminOrderRow {
  const hours = hoursSince(statusChangedAt(o), now);
  const open = !["delivered", "canceled"].includes(o.status);
  return {
    id: o.id, createdAt: o.createdAt, status: o.status, customerStatus: o.customerStatus ?? customerStatusFor(o), payment: { status: o.payment.status },
    paymentMethod: o.paymentMethod?.type ?? null, itemCount: o.items.reduce((s, i) => s + i.qty, 0), total: o.finalTotal ?? o.totals.total,
    deliveredAt: o.history?.find((h) => h.status === "delivered")?.at ?? null, customer: o.contact.fullName, phone: o.contact.phone, email: o.contact.email,
    method: o.fulfilment.type === "pickup" ? "pickup" : o.fulfilment.method, deliveryDate: o.fulfilment.date ?? null,
    zoneId: o.fulfilment.zone?.id ?? o.fulfilment.address?.zone?.id ?? null, slot: o.fulfilment.slot ?? null, trackingNumber: o.tracking?.number ?? null,
    // prototype: time in the current stage is shown for every order; only open stages can lag
    hoursInStage: Math.round(hours * 10) / 10, lagging: open && isLagging(o.status, hours),
  };
}

function detail(o: OrderRecord): AdminOrder {
  const u = o.customerId ? users().find((x) => x.id === o.customerId) : undefined;
  const { customerId: _c, cartId: _cart, paymentRef: _p, ...view } = o;
  return {
    ...view, statusLabel: statusLabel(o), customerStatus: o.customerStatus ?? customerStatusFor(o),
    customer: u ? { id: u.id, name: u.name, email: u.email, phone: u.phone, orders: orders().filter((x) => x.customerId === u.id).length, blocked: u.status === "blocked" } : null,
    shipment: shipments()[o.id] ?? null,
    customerNotes: customerNotesFor(o.customerId).slice(0, 3),
  };
}

function ensureTracking(o: OrderRecord, driverId?: string | null): Tracking {
  const digits = o.id.replace(/\D/g, "");
  o.tracking ??= { number: `DMX00${digits}`, carrier: "DailyMarket Fleet", driver: null, collectionCode: o.fulfilment.type === "pickup" ? digits.slice(-4) : null };
  const d = driverId ? DRIVERS.find((x) => x.id === driverId) : null;
  if (d) o.tracking.driver = { name: d.name, phone: d.phone, vehicle: d.vehicle };
  return o.tracking;
}

function shipmentEvent(o: OrderRecord, status: ShipmentStatus, note?: string | null) {
  const s = (shipments()[o.id] ??= { status: null, events: [] });
  s.status = status;
  s.events.push({ status, at: nowIso(), note: note ?? null });
}

class MoveError {
  constructor(readonly reason: string, readonly message: string) {}
}

/** The order state machine with its side effects (tracking, COD collected, refund on cancel). */
function move(o: OrderRecord, to: OrderStatus, staff: MockUser, note?: string | null, driverId?: string | null) {
  if (!ORDER_STATUSES.includes(to) || to === "ordered") throw new MoveError("VALIDATION_FAILED", "Choose confirmed, packed, in_transit, delivered or canceled");
  if (!canMove(o.status, to)) throw new MoveError("BAD_TRANSITION", `That status change is not allowed (${o.status} → ${to}).`);
  o.status = to;
  o.history = [...(o.history ?? []), { status: to, at: nowIso(), by: staff.name, note: note || null }];
  o.canCancel = to === "confirmed"; // customers may cancel while ordered / confirmed
  if (to === "in_transit") {
    ensureTracking(o, driverId);
    shipmentEvent(o, o.fulfilment.type === "pickup" ? "ready_for_pickup" : "out_for_delivery");
  }
  if (to === "delivered") {
    if (o.paymentMethod?.type === "cod" && o.payment.status === "cod_due") o.payment = { ...o.payment, status: "paid", paidAt: nowIso() };
    o.pointsCredited = o.pointsToEarn ?? 0;
    shipmentEvent(o, "delivered");
  }
  if (to === "canceled") {
    // staff cancel: what was paid goes back to the original payment method
    const left = paidLeft(o);
    if (left > 0) issueRefund(o, left, "original", "Order canceled");
    else if (o.payment.status === "cod_due" || o.payment.status === "unpaid") o.payment = { ...o.payment, status: "failed" };
  }
  o.customerStatus = customerStatusFor(o);
  recordAudit(staff, "order.status", "order", o.id, `Order ${o.id} → ${ORDER_STATUS_LABEL[to]}`, note || null);
}

// ------------------------------------------------------------------ list filters

function filterOrders(request: Request): OrderRecord[] {
  const q = query(request);
  const now = Date.now();
  let list = orders();
  const text = (q.get("q") ?? "").trim().toLowerCase();
  if (text) {
    const digits = text.replace(/\D/g, "");
    list = list.filter((o) => {
      const hay = `${o.id} ${o.contact.fullName} ${o.contact.email} ${o.items.map((i) => i.name).join(" ")} ${o.tracking?.number ?? ""}`.toLowerCase();
      return hay.includes(text) || (digits.length >= 4 && (o.contact.phone.replace(/\D/g, "").includes(digits) || o.id.replace(/\D/g, "").includes(digits)));
    });
  }
  const stage = q.get("stage") || q.get("status");
  if (stage === "lagging") list = list.filter((o) => row(o, now).lagging);
  else if (stage) list = list.filter((o) => o.status === stage);
  const pay = q.get("payment");
  if (pay === "paid") list = list.filter((o) => o.payment.status === "paid");
  if (pay === "unpaid") list = list.filter((o) => ["unpaid", "failed", "pending"].includes(o.payment.status) && o.paymentMethod?.type !== "cod");
  if (pay === "cod") list = list.filter((o) => o.paymentMethod?.type === "cod");
  if (pay === "refunded") list = list.filter((o) => ["refunded", "partially_refunded"].includes(o.payment.status) || (o.refunds?.length ?? 0) > 0);
  const method = q.get("method");
  if (method === "pickup") list = list.filter((o) => o.fulfilment.type === "pickup");
  else if (method) list = list.filter((o) => o.fulfilment.type !== "pickup" && o.fulfilment.method === method);
  const from = q.get("from");
  const to = q.get("to");
  if (from) list = list.filter((o) => klDate(o.createdAt) >= from);
  if (to) list = list.filter((o) => klDate(o.createdAt) <= to);
  return list;
}

function sortRows(rows: AdminOrderRow[], sort: string | null, changed: Map<string, string>): AdminOrderRow[] {
  const s = sort || "lagging"; // prototype default: needs attention first
  const by = <T,>(f: (r: AdminOrderRow) => T, dir: 1 | -1) => (a: AdminOrderRow, b: AdminOrderRow) => {
    const x = f(a), y = f(b);
    return x > y ? dir : x < y ? -dir : b.createdAt.localeCompare(a.createdAt);
  };
  const presets: Record<string, (a: AdminOrderRow, b: AdminOrderRow) => number> = {
    newest: by((r) => r.createdAt, -1),
    oldest: by((r) => r.createdAt, 1),
    "total-desc": by((r) => r.total, -1),
    lagging: (a, b) => Number(b.lagging) - Number(a.lagging) || b.hoursInStage - a.hoursInStage,
  };
  if (presets[s]) return [...rows].sort(presets[s]);
  const [field, d] = s.split(",");
  const dir = d === "desc" ? -1 : 1;
  const fields: Record<string, (r: AdminOrderRow) => string | number> = {
    createdAt: (r) => r.createdAt, total: (r) => r.total, status: (r) => ORDER_STATUSES.indexOf(r.status), orderNumber: (r) => r.id,
    customer: (r) => r.customer.toLowerCase(), statusChangedAt: (r) => changed.get(r.id) ?? r.createdAt,
  };
  return [...rows].sort(by(fields[field] ?? fields.createdAt, dir));
}

// ------------------------------------------------------------------ reports

function salesReport(days: number): SalesReport {
  const since = Date.now() - days * 864e5;
  const inRange = orders().filter((o) => new Date(o.createdAt).getTime() >= since);
  const valid = inRange.filter((o) => o.status !== "canceled");
  const amount = (o: OrderRecord) => o.finalTotal ?? o.totals.total;
  const revenue = roundRM(valid.reduce((s, o) => s + amount(o), 0));
  // prototype: bars use each order's checkout total; top products use the ordered line totals
  const byDay = Array.from({ length: days }, (_, i) => {
    const date = klDate(Date.now() - (days - 1 - i) * 864e5);
    const list = valid.filter((o) => klDate(o.createdAt) === date);
    return { date, revenue: roundRM(list.reduce((s, o) => s + o.totals.total, 0)), orders: list.length };
  });
  const top = new Map<string, { productId: string; name: string; qty: number; sales: number }>();
  valid.forEach((o) => o.items.forEach((i) => {
    const t = top.get(i.productId) ?? { productId: i.productId, name: i.name.split("|")[0].trim(), qty: 0, sales: 0 };
    t.qty += i.qty;
    t.sales = roundRM(t.sales + i.lineTotal);
    top.set(i.productId, t);
  }));
  const couponUses = new Map<string, number>();
  valid.forEach((o) => o.coupon && couponUses.set(o.coupon, (couponUses.get(o.coupon) ?? 0) + 1));
  return {
    days, revenue, orders: valid.length, aov: valid.length ? roundRM(revenue / valid.length) : 0,
    refunds: roundRM(inRange.reduce((s, o) => s + (o.refunds ?? []).reduce((a, r) => a + r.amount, 0), 0)),
    sst: roundRM(valid.reduce((s, o) => s + (o.totals.sst ?? 0), 0)), byDay,
    topProducts: [...top.values()].sort((a, b) => b.sales - a.sales).slice(0, 8),
    coupons: [...couponUses.entries()].map(([code, uses]) => ({ code, uses })).sort((a, b) => b.uses - a.uses),
  };
}

/** The prototype's two exports (admin-ops.js exportCsv): orders, and product sales without canceled orders. */
function exportCsv(type: string, days: number): string {
  const since = Date.now() - days * 864e5;
  const list = orders().filter((o) => new Date(o.createdAt).getTime() >= since);
  if (type === "orders") {
    return toCsv(
      ["order_id", "date", "status", "customer", "items", "subtotal", "discount", "sst", "shipping", "total", "refunded", "payment"],
      list.map((o) => [
        o.id, o.createdAt, o.status, o.contact.fullName, o.items.reduce((s, i) => s + i.qty, 0), o.totals.subtotal, o.totals.discount || 0,
        o.totals.sst || 0, o.totals.shipping ?? 0, o.totals.total, roundRM((o.refunds ?? []).reduce((s, r) => s + r.amount, 0)),
        o.paymentMethod?.type === "cod" ? "cod" : ["paid", "partially_refunded", "refunded"].includes(o.payment.status) ? "paid" : "unpaid",
      ]),
    );
  }
  return toCsv(["product_id", "name", "qty", "sales"], productRows(list));
}

function productRows(list: OrderRecord[]): unknown[][] {
  const m = new Map<string, [string, string, number, number]>();
  list.filter((o) => o.status !== "canceled").forEach((o) => o.items.forEach((i) => {
    const r = m.get(i.productId) ?? [i.productId, i.name, 0, 0];
    r[2] += i.qty;
    r[3] = roundRM(r[3] + i.lineTotal);
    m.set(i.productId, r);
  }));
  return [...m.values()];
}

function checkDays(raw: string | null): number {
  const d = Number(raw ?? 30);
  if (!Number.isInteger(d) || d < 1 || d > 366) throw invalid({ days: "Choose 1 to 366 days" });
  return d;
}

const SHIPMENT_STATUSES: ShipmentStatus[] = ["packed", "out_for_delivery", "ready_for_pickup", "delivered", "failed"];

// ------------------------------------------------------------------ handlers

export const handlers: RequestHandler[] = [
  route("admin.dashboard", ({ request }) => {
    requireAdmin(request);
    ensureDemo();
    ensureClaimDemo();
    const now = Date.now();
    const today = klDate(now);
    const weekAgo = now - 7 * 864e5;
    // prototype shell KPIs: every order placed today; revenue = non-canceled checkout totals of the last 7 days
    const valid = orders().filter((o) => o.status !== "canceled");
    const todays = orders().filter((o) => klDate(o.createdAt) === today);
    const week = valid.filter((o) => new Date(o.createdAt).getTime() >= weekAgo);
    const data: Dashboard = {
      ordersToday: todays.length, revenueToday: roundRM(todays.filter((o) => o.status !== "canceled").reduce((s, o) => s + o.totals.total, 0)),
      revenue7d: roundRM(week.reduce((s, o) => s + o.totals.total, 0)), orders7d: week.length,
      lowStock: products().filter((p) => p.status !== "archived" && p.variants.reduce((n, v) => n + (v.stock ?? 0), 0) <= 10).length,
      openClaims: claims().filter((c) => c.status === "open").length,
      activeCoupons: coupons().filter((c) => c.active && (!c.expiresAt || c.expiresAt.slice(0, 10) >= today)).length,
      stages: ORDER_STATUSES.map((id) => {
        const list = orders().filter((o) => o.status === id);
        return { id, count: list.length, lagging: LAGGING_HOURS[id] == null ? 0 : list.filter((o) => row(o, now).lagging).length };
      }),
    };
    return ok(data);
  }),

  route("admin.orders.list", ({ request }) => {
    requireAdmin(request, "orders");
    ensureDemo();
    const now = Date.now();
    const list = filterOrders(request);
    const changed = new Map(list.map((o) => [o.id, statusChangedAt(o)]));
    return paged(request, sortRows(list.map((o) => row(o, now)), query(request).get("sort"), changed));
  }),

  route("admin.orders.bulkStatus", async ({ request }) => {
    const staff = requireAdmin(request, "orders");
    const b = await body<{ ids?: string[]; status?: OrderStatus; note?: string }>(request);
    if (!Array.isArray(b.ids) || !b.ids.length) return invalid({ ids: "Select at least one order" });
    if (b.ids.length > 100) return invalid({ ids: "Up to 100 orders at a time" });
    if (!b.status || !["confirmed", "packed", "in_transit", "delivered", "canceled"].includes(b.status)) return invalid({ status: "Choose confirmed, packed, in_transit, delivered or canceled" });
    const errors: BulkResult["errors"] = [];
    b.ids.forEach((id, index) => {
      const o = orders().find((x) => x.id === id);
      if (!o) return errors.push({ index, id, code: "NOT_FOUND", message: `order ${id} was not found` });
      try {
        move(o, b.status!, staff, b.note?.trim() || null);
      } catch (e) {
        if (e instanceof MoveError) errors.push({ index, id, code: e.reason, message: e.message });
        else throw e;
      }
    });
    persist();
    const result: BulkResult = { requested: b.ids.length, succeeded: b.ids.length - errors.length, errors };
    return ok(result);
  }),

  route("admin.orders.get", ({ request, params }) => {
    requireAdmin(request, "orders");
    ensureDemo();
    return ok(detail(findOrder(params.id)));
  }),

  route("admin.orders.updateStatus", async ({ request, params }) => {
    const staff = requireAdmin(request, "orders");
    const o = findOrder(params.id);
    const b = await body<{ status?: OrderStatus; note?: string; driverId?: string }>(request);
    if (!b.status) return invalid({ status: "Choose confirmed, packed, in_transit, delivered or canceled" });
    if ((b.note?.length ?? 0) > 500) return invalid({ note: "Keep the note under 500 characters" });
    try {
      move(o, b.status, staff, b.note?.trim() || null, b.driverId);
    } catch (e) {
      if (e instanceof MoveError) return e.reason === "VALIDATION_FAILED" ? invalid({ status: e.message }) : conflict(e.reason, e.message);
      throw e;
    }
    persist();
    return ok({ id: o.id, status: o.status, statusLabel: statusLabel(o), tracking: o.tracking ?? null, history: o.history ?? [] });
  }),

  route("admin.orders.adjust", async ({ request, params }) => {
    const staff = requireAdmin(request, "orders");
    const o = findOrder(params.id);
    if (!canAdjust(o.status)) return conflict("LOCKED", o.status === "in_transit" ? "This order is already out for delivery." : `This order can't be adjusted any more (${o.status}).`);
    const b = await body<{ items?: { index: number; actualGrams?: number | null; outcome?: string; substituteName?: string | null }[]; note?: string }>(request);
    if (!Array.isArray(b.items) || !b.items.length) return invalid({ items: "Add at least one item" });
    const fields: Record<string, string> = {};
    const reqItems: AdjustRequestItem[] = b.items.map((it, i) => {
      const outcome = (it.outcome === "as_ordered" ? "as-ordered" : it.outcome) as Outcome;
      if (!["as-ordered", "substituted", "unavailable"].includes(outcome)) fields[`items[${i}].outcome`] = "Choose as-ordered, substituted or unavailable";
      return { index: Number(it.index), actualGrams: it.actualGrams == null ? null : Number(it.actualGrams), outcome, substituteName: it.substituteName };
    });
    if (Object.keys(fields).length) return invalid(fields);
    const { lines, opts } = adjustInputs(o);
    let res;
    try {
      res = computeAdjustment(lines, reqItems, opts);
    } catch (e) {
      if (e instanceof AdjustError) return invalid({ [e.field]: e.message });
      throw e;
    }
    const staffNote = b.note?.trim() || null;
    let holdLeft = res.chargedFromHold;
    for (const c of res.changes) {
      const it = o.items[c.index];
      Object.assign(it, { outcome: c.outcome, actualGrams: c.actualGrams, substituteName: c.substituteName ?? undefined, finalTotal: c.finalLineTotal });
      if (c.delta !== 0) {
        const charged = c.delta > 0 ? Math.min(c.delta, holdLeft) : 0;
        holdLeft = roundRM(holdLeft - charged);
        o.adjustments = [...(o.adjustments ?? []), { at: nowIso(), amount: c.delta, by: staff.name, note: staffNote ? `${c.note}. ${staffNote}` : c.note, charged }];
      }
    }
    o.finalTotal = res.finalTotal;
    o.holdReleased = true;
    let refund = null;
    // FPX / e-wallet / card already paid the checkout total: refund the difference to the original payment
    if (res.settlement === "refund" && refundableAmount(o) > 0) {
      refund = issueRefund(o, Math.min(-res.difference, refundableAmount(o)), "original", "Weight / item adjustment");
    }
    recordAudit(staff, "order.adjust", "order", o.id, `Order ${o.id} weighed / adjusted`, res.difference ? `${res.difference < 0 ? "refund" : "charge"} ${formatRM(Math.abs(res.difference))}` : "no change");
    persist();
    return ok({ id: o.id, difference: res.difference, final: res.finalTotal, settlement: res.settlement, refund, chargedFromHold: res.chargedFromHold, items: o.items });
  }),

  route("admin.orders.refund", async ({ request, params }) => {
    const staff = requireAdmin(request, "orders");
    const o = findOrder(params.id);
    const b = await body<{ amount?: number | string; to?: string; reason?: string }>(request);
    const fields: Record<string, string> = {};
    const amount = roundRM(Number(b.amount));
    if (!(amount >= 0.01)) fields.amount = "Enter an amount.";
    if (b.to !== "original" && b.to !== "wallet") fields.to = "to is original or wallet";
    if (Object.keys(fields).length) return invalid(fields);
    // the reason is optional (prototype)
    const reason = b.reason?.trim() ?? "";
    return idempotent(request, `refund:${o.id}`, () => {
      const rec = issueRefund(o, amount, b.to as "original" | "wallet", reason);
      recordAudit(staff, "order.refund", "order", o.id, `Refund ${formatRM(amount)} on ${o.id}`, `${b.to} · ${reason}`);
      return { status: 201, data: rec };
    });
  }),

  route("admin.orders.note", async ({ request, params }) => {
    const staff = requireAdmin(request, "orders");
    const o = findOrder(params.id);
    const { text } = await body<{ text?: string }>(request);
    if (!text?.trim()) return invalid({ text: "Write a note first." });
    if (text.length > 2000) return invalid({ text: "Keep notes under 2000 characters" });
    const note = { text: text.trim(), by: staff.name, at: nowIso() };
    o.notes = [...(o.notes ?? []), note];
    recordAudit(staff, "order.note", "order", o.id, `Note on ${o.id}`, note.text);
    persist();
    return created(note);
  }),

  route("admin.orders.einvoice", async ({ request, params }) => {
    const staff = requireAdmin(request, "orders");
    const o = findOrder(params.id);
    const b = await body<{ action?: string; reason?: string }>(request);
    if (b.action !== "issue" && b.action !== "reject") return invalid({ action: "Choose issue or reject" });
    if (!o.einvoice) return rule("NO_EINVOICE", "This order has no e-Invoice request.");
    if (o.einvoice.status === "issued") return conflict("ALREADY_ISSUED", `e-Invoice ${o.einvoice.uin ?? ""} was already issued.`.trim());
    if (b.action === "issue") {
      o.einvoice = { ...o.einvoice, status: "issued", uin: `LHDN-${1_000_000_000 + Math.floor(Math.random() * 8_999_999_999)}`, issuedAt: nowIso() };
      recordAudit(staff, "order.einvoice", "order", o.id, `e-Invoice issued for ${o.id}`, o.einvoice.uin);
    } else {
      if (!b.reason?.trim()) return invalid({ reason: "Tell the customer why" });
      o.einvoice = { ...o.einvoice, status: "rejected" };
      recordAudit(staff, "order.einvoice", "order", o.id, `e-Invoice rejected for ${o.id}`, b.reason.trim());
    }
    persist();
    return ok(o.einvoice);
  }),

  route("admin.orders.packingSlip", ({ request, params }) => {
    requireAdmin(request, "orders");
    const o = findOrder(params.id);
    return ok({ url: `https://cdn.dailymarket.com.my/slips/${o.id}.pdf` });
  }),

  route("admin.orders.assignDriver", async ({ request, params }) => {
    const staff = requireAdmin(request, "orders");
    const o = findOrder(params.id);
    const { driverId } = await body<{ driverId?: string }>(request);
    const d = DRIVERS.find((x) => x.id === driverId);
    if (!d) return invalid({ driverId: "Choose a driver" });
    if (o.fulfilment.type === "pickup") return conflict("PICKUP", "Pickup orders don't need a driver.");
    ensureTracking(o, d.id);
    recordAudit(staff, "order.driver", "order", o.id, `Driver for ${o.id}`, d.name);
    persist();
    return ok({ id: o.id, status: shipments()[o.id]?.status ?? "assigned", tracking: o.tracking });
  }),

  route("admin.orders.shipment", async ({ request, params }) => {
    const staff = requireAdmin(request, "orders");
    const o = findOrder(params.id);
    const b = await body<{ status?: ShipmentStatus; note?: string }>(request);
    if (!b.status || !SHIPMENT_STATUSES.includes(b.status)) return invalid({ status: "Choose packed, out_for_delivery, ready_for_pickup, delivered or failed" });
    const note = b.note?.trim() || null;
    try {
      if ((b.status === "out_for_delivery" || b.status === "ready_for_pickup") && o.status === "packed") move(o, "in_transit", staff, note);
      else if (b.status === "delivered" && o.status === "in_transit") move(o, "delivered", staff, note);
      else if (b.status === "delivered" || b.status === "out_for_delivery" || b.status === "ready_for_pickup") {
        if (o.status !== "in_transit" && o.status !== "delivered") return conflict("BAD_TRANSITION", `The order is ${o.status}; pack it first.`);
        shipmentEvent(o, b.status, note);
      } else {
        if (o.status === "canceled") return conflict("CLOSED", "This order was canceled.");
        shipmentEvent(o, b.status, note);
        if (b.status === "failed") o.history = [...(o.history ?? []), { status: o.status, at: nowIso(), by: staff.name, note: `Delivery attempt failed${note ? `: ${note}` : ""}` }];
      }
    } catch (e) {
      if (e instanceof MoveError) return conflict(e.reason, e.message);
      throw e;
    }
    recordAudit(staff, "order.shipment", "order", o.id, `Shipment ${o.id}: ${b.status.replace(/_/g, " ")}`, note);
    persist();
    return ok({ id: o.id, status: shipments()[o.id]?.status ?? b.status, tracking: o.tracking ?? null });
  }),

  route("admin.reports.sales", ({ request }) => {
    requireAdmin(request, "reports");
    return ok(salesReport(checkDays(query(request).get("days"))));
  }),

  route("admin.reports.export", ({ request, params }) => {
    const staff = requireAdmin(request, "reports");
    const type = String(params.type);
    if (type !== "orders" && type !== "products") return notFound("report", type);
    const days = checkDays(query(request).get("days"));
    recordAudit(staff, "report.export", "report", type, `Exported ${type} CSV (last ${days} days)`);
    // UTF-8 BOM so Excel opens Chinese / Malay names correctly (prototype)
    return new HttpResponse(`\ufeff${exportCsv(type, days)}`, {
      status: 200,
      headers: { "Content-Type": "text/csv;charset=UTF-8", "Content-Disposition": `attachment; filename="dailymarket-${type}-last-${days}-days.csv"` },
    });
  }),
];
