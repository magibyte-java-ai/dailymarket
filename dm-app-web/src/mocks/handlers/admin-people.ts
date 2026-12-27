/* Mock handlers: admin.customers.* (incl. wallet), admin.claims.*, admin.audit.list, admin.staff.*, admin.roles.*, notifications.send.
 *
 * Exports for other mock areas:
 *   recordAudit(user, action, entityType, entityId, summary, detail?)  – append to the audit log (admin.audit.list)
 * (claims come from area C's slice in care.ts; admin-only fields live in "claimAdminMeta")
 *   issueRefund(order, amount, to, reason)                              – refund with the OVER_REFUND rule (+ wallet credit)
 *   creditWallet(customerId, amount, reason, ref?)                      – signed wallet ledger entry
 */
import { HttpResponse, type RequestHandler } from "msw";
import type { OrderSummary, RefundRecord, User } from "@/api/types";
import { DEFAULT_ROLES, NOTIFICATION_TEMPLATES, PERMISSIONS, expandPermissions, fillTemplate, refundableAmount } from "@/features/admin-ops/logic";
import { pushNotification } from "./notifications";
import type { AdminClaim, AuditEntry, CustomerDetail, CustomerRow, Role, StaffMember, WalletTxn } from "@/features/admin-ops/types";
import { formatRM, roundRM } from "@/lib/format";
import { defineSlice, nextId, nowIso, persist } from "../db";
import { body, created, invalid, noContent, notFound, ok, paged, problem, query, requireAdmin, route, rule, conflict } from "../http";
import { orders, users, type MockUser, type OrderRecord } from "../shared";
import { addresses, pointsBalance, walletBalance, wallets, type LedgerEntry } from "../shared-commerce";
import { claims, type ClaimRecord } from "./care";

// ================================================================== audit log

export type AuditRecord = AuditEntry;

export const auditLog = defineSlice<AuditRecord[]>("auditLog", () => {
  const ago = (h: number) => new Date(Date.now() - h * 3600e3).toISOString();
  return [
    { id: "au_3", at: ago(3), staff: "Kumar S.", staffId: "stf_9002", action: "Moved DM-888806 from confirmed to packed", actionCode: "order.status", entityType: "order", entityId: "DM-888806", detail: null },
    { id: "au_2", at: ago(26), staff: "Aina Rahman", staffId: "stf_9001", action: "Refund RM15.00 on DM-888804", actionCode: "order.refund", entityType: "order", entityId: "DM-888804", detail: "wallet · Canceled order" },
    { id: "au_1", at: ago(72), staff: "Aina Rahman", staffId: "stf_9001", action: "Invited Kumar S. as Packer", actionCode: "staff.invite", entityType: "staff", entityId: "stf_9002", detail: null },
  ];
});

type Actor = Pick<MockUser, "id" | "name"> | User | null | undefined;

type AuditObject = { staff: Actor; action: string; detail?: string | null; entityType?: string; entityId?: string };

/**
 * Appends an audit entry. `action` is the machine code ("order.refund"), `summary` the human text.
 * Also accepts the object form `recordAudit({ staff, action, detail, entityType?, entityId? })` (used by admin-catalog.ts),
 * where `action` is the human text.
 */
export function recordAudit(entry: AuditObject): AuditRecord;
export function recordAudit(user: Actor, action: string, entityType: string, entityId: string, summary: string, detail?: string | null): AuditRecord;
export function recordAudit(userOrEntry: Actor | AuditObject, action?: string, entityType?: string, entityId?: string, summary?: string, detail?: string | null): AuditRecord {
  if (userOrEntry && "staff" in userOrEntry && action === undefined) {
    const e = userOrEntry;
    const type = e.entityType ?? "catalog";
    return recordAudit(e.staff, `${type}.change`, type, e.entityId ?? "", e.action, e.detail ?? null);
  }
  const user = userOrEntry as Actor;
  const entry: AuditRecord = {
    id: `au_${nextId("audit", 100)}`, at: nowIso(), staff: user?.name ?? "System", staffId: user?.id ?? null,
    action: summary ?? "", actionCode: action ?? "", entityType: entityType ?? "", entityId: entityId ?? "", detail: detail ?? null,
  };
  auditLog().unshift(entry);
  if (auditLog().length > 2000) auditLog().length = 2000;
  persist();
  return entry;
}

// ================================================================== idempotency (refunds, wallet changes)

const idem = defineSlice<Record<string, { status: number; data: unknown }>>("adminIdempotency", () => ({}));

/** Replays the stored response for a repeated Idempotency-Key (scoped per endpoint). */
export function idempotent(request: Request, scope: string, run: () => { status: number; data: unknown }): Response {
  const key = request.headers.get("Idempotency-Key");
  const k = key ? `${scope}:${key}` : null;
  if (k && idem()[k]) {
    const prev = idem()[k];
    return HttpResponse.json({ data: prev.data } as never, { status: prev.status, headers: { "Idempotent-Replayed": "true" } });
  }
  const res = run();
  if (k) {
    idem()[k] = res;
    persist();
  }
  return HttpResponse.json({ data: res.data } as never, { status: res.status });
}

// ================================================================== wallet & refunds

export function creditWallet(customerId: string, amount: number, reason: string, ref?: string): LedgerEntry {
  const all = wallets();
  all[customerId] ??= { frozen: false, entries: [] };
  const entry: LedgerEntry = { id: `w${nextId("walletEntry", 100)}`, at: nowIso(), amount: roundRM(amount), reason, ref };
  all[customerId].entries.push(entry);
  persist();
  return entry;
}

function txnType(e: LedgerEntry): WalletTxn["type"] {
  if (/^refund/i.test(e.reason) || e.ref?.startsWith("RF-")) return "refund";
  if (/^referral/i.test(e.reason)) return "referral";
  if (e.ref === "ADMIN") return e.amount < 0 ? "debit" : "credit";
  return e.amount < 0 ? "spend" : "credit";
}

const toTxn = (e: LedgerEntry): WalletTxn => ({ id: e.id, type: txnType(e), amount: e.amount, note: e.reason, at: e.at });

/** Refund on an order: never more than its final total minus earlier refunds (422 OVER_REFUND). Throws problem responses. */
export function issueRefund(order: OrderRecord, amount: number, to: "original" | "wallet", reason: string): RefundRecord {
  const a = roundRM(amount);
  if (!(a > 0)) throw invalid({ amount: "Enter an amount." });
  const max = refundableAmount(order);
  if (a > max + 0.001) throw rule("OVER_REFUND", `You can refund up to ${formatRM(max)}.`);
  if (to === "wallet" && !order.customerId) throw rule("NO_ACCOUNT", "Store credit needs a registered account. Refund to the original payment instead.");
  const rec: RefundRecord = { id: `RF-${String(nextId("refund", 466200)).padStart(6, "0")}`, amount: a, to, reason, at: nowIso(), status: to === "wallet" ? "completed" : "processing" };
  order.refunds = [...(order.refunds ?? []), rec];
  order.payment = { ...order.payment, status: refundableAmount(order) <= 0.001 ? "refunded" : "partially_refunded" };
  if (to === "wallet" && order.customerId) creditWallet(order.customerId, a, `Refund for ${order.id}${reason ? ` (${reason})` : ""}`, rec.id);
  persist();
  return rec;
}

// ================================================================== claims

/** Admin-only claim fields that area C's ClaimRecord (care.ts, the one claims slice) doesn't carry. */
const claimMeta = defineSlice<Record<string, { refundTo?: "wallet" | "original" | null; resolvedBy?: string | null }>>("claimAdminMeta", () => ({}));

/** One-time demo: open claims to review (care.ts seeds only an approved one). */
const claimDemo = defineSlice<{ added: boolean }>("claimAdminDemo", () => ({ added: false }));
export function ensureClaimDemo() {
  if (claimDemo().added) return;
  claimDemo().added = true;
  const ago = (d: number) => new Date(Date.now() - d * 864e5).toISOString();
  const item = (orderId: string, index: number, reason: string) => {
    const it = orders().find((o) => o.id === orderId)?.items[index];
    return it ? { index, productId: it.productId, name: it.name.split("|")[0].trim(), variant: it.variant, qty: 1, reason, amount: roundRM(it.lineTotal / it.qty) } : null;
  };
  const demo: ClaimRecord[] = [];
  const a = item("DM-888807", 0, "Not fresh / spoiled");
  if (a && !claims().some((c) => c.id === "CLM-466131")) {
    demo.push({ id: "CLM-466131", orderId: "DM-888807", customerId: "usr_1004", customer: "Mei Ling Tan", items: [a], note: "The salmon smelled off when I opened it.", photos: orders().find((o) => o.id === "DM-888807")?.items[0]?.image ? [orders().find((o) => o.id === "DM-888807")!.items[0].image!] : [], resolution: "wallet", amount: a.amount, status: "open", createdAt: ago(1) });
  }
  const b = item("DM-888801", 0, "Weight much lower than ordered");
  if (b && !claims().some((c) => c.id === "CLM-466129")) {
    demo.push({ id: "CLM-466129", orderId: "DM-888801", customerId: "usr_1001", customer: "John Daily", items: [b], note: "The grouper looked much smaller than 500 g.", photos: [], resolution: "original", amount: b.amount, status: "open", createdAt: ago(2) });
  }
  claims().unshift(...demo);
  persist();
}

function claimView(c: ClaimRecord): AdminClaim {
  const meta = claimMeta()[c.id] ?? {};
  return {
    id: c.id, orderId: c.orderId, customer: c.customer, customerId: c.customerId,
    items: c.items.map((it) => ({ index: it.index, qty: it.qty, reason: it.reason, name: it.name, amount: it.amount })),
    note: c.note, photos: c.photos, resolution: c.resolution, amount: c.amount, status: c.status,
    refundAmount: c.refundAmount ?? (c.status === "approved" ? c.amount : null),
    refundTo: meta.refundTo ?? (c.status === "approved" ? (c.resolution === "original" ? "original" : "wallet") : null),
    reply: c.reply ?? null, resolvedAt: c.resolvedAt ?? null, createdAt: c.createdAt,
  };
}

// ================================================================== customers

const customerNotes = defineSlice<Record<string, { text: string; by: string; at: string }[]>>("customerNotes", () => ({
  usr_1001: [{ text: "Prefers morning slots. Call before delivery.", by: "Aina Rahman", at: "2026-11-02T10:00:00+08:00" }],
}));
const customerMeta = defineSlice<Record<string, { blockedReason?: string | null }>>("customerMeta", () => ({}));

/** Staff notes about a customer, newest first (shown on the customer page and on their orders). */
export const customerNotesFor = (customerId: string | null | undefined) => (customerId ? (customerNotes()[customerId] ?? []) : []);

const customersOnly = () => users().filter((u) => u.kind === "customer" && u.status !== "deleted");
const ordersOf = (id: string) => orders().filter((o) => o.customerId === id);

function customerRow(u: MockUser): CustomerRow {
  const list = ordersOf(u.id);
  const valid = list.filter((o) => o.status !== "canceled");
  return {
    id: u.id, name: u.name, email: u.email, phone: u.phone, orders: list.length,
    spent: roundRM(valid.reduce((s, o) => s + (o.finalTotal ?? o.totals.total), 0)),
    last: list.reduce<string | null>((m, o) => (!m || o.createdAt > m ? o.createdAt : m), null),
    blocked: u.status === "blocked", status: u.status, lang: u.lang, createdAt: u.createdAt,
  };
}

function orderSummary(o: OrderRecord): OrderSummary {
  return {
    id: o.id, status: o.status, customerStatus: o.customerStatus, createdAt: o.createdAt, total: o.finalTotal ?? o.totals.total,
    itemCount: o.items.reduce((s, i) => s + i.qty, 0), firstItem: o.items[0] ? { name: o.items[0].name, image: o.items[0].image } : undefined,
    paymentStatus: o.payment.status, fulfilment: { type: o.fulfilment.type, method: o.fulfilment.method, date: o.fulfilment.date, slot: o.fulfilment.slot },
  };
}

function customerDetail(u: MockUser): CustomerDetail {
  const row = customerRow(u);
  const list = ordersOf(u.id).sort((a, b) => b.createdAt.localeCompare(a.createdAt));
  return {
    ...row, orders: list.map(orderSummary), orderCount: list.length, wallet: walletBalance(u.id),
    walletTxns: [...(wallets()[u.id]?.entries ?? [])].sort((a, b) => b.at.localeCompare(a.at)).map(toTxn),
    points: pointsBalance(u.id), notes: (customerNotes()[u.id] ?? []).map((n, index) => ({ index, ...n, visibleTo: "staff" })),
    addresses: addresses()[u.id] ?? [], blockedReason: customerMeta()[u.id]?.blockedReason ?? null,
  };
}

function findCustomer(id: unknown): MockUser {
  const u = customersOnly().find((x) => x.id === id);
  if (!u) throw notFound("customer", id);
  return u;
}

// ================================================================== staff & roles

// The prototype's six permissions and five roles (commerce-ext.js), shared with the UI in features/admin-ops/logic.ts.
export { PERMISSIONS };
const PERM_IDS = PERMISSIONS.map((p) => p.id);

interface RoleRecord {
  id: string;
  label: string;
  permissions: string[];
  locked: boolean;
}

// v2: the prototype permission set (orders, catalog, marketing, customers, reports, settings)
export const roles = defineSlice<RoleRecord[]>("staffRolesV2", () => DEFAULT_ROLES.map((r) => ({ ...r, permissions: [...r.permissions] })));

const staffOnly = () => users().filter((u) => u.kind === "staff" && u.status !== "deleted");

function roleView(r: RoleRecord): Role {
  return { id: r.id, label: r.label, permissions: r.locked ? [...PERM_IDS] : r.permissions, locked: r.locked, staffCount: staffOnly().filter((s) => s.roleCode === r.id).length };
}

function staffView(u: MockUser): StaffMember {
  const invited = !u.password;
  return { id: u.id, name: u.name, email: u.email, role: u.roleCode ?? "", active: u.status === "active", invited, invitedAt: invited ? (u.createdAt ?? null) : null, lastLoginAt: null };
}

/** Gives every staff member with this role its current label and permissions (requireAdmin reads users). */
function syncRole(r: RoleRecord) {
  for (const u of staffOnly().filter((s) => s.roleCode === r.id)) {
    u.role = r.label;
    u.permissions = r.locked ? ["*"] : expandPermissions(r.permissions);
  }
}

/** Seed staff (shared.ts) get their role's current permissions, e.g. the Packer has orders only, like the prototype. */
function syncAllRoles() {
  try {
    roles().forEach(syncRole);
    persist();
  } catch {
    /* storage not ready: synced again on the next role change */
  }
}
syncAllRoles();

const slugify = (s: string) => s.toLowerCase().normalize("NFKD").replace(/[^\w\s-]/g, "").trim().replace(/[\s_]+/g, "-").replace(/-+/g, "-");

// ================================================================== handlers

export const handlers: RequestHandler[] = [
  // ---------------- customers ----------------
  route("admin.customers.list", ({ request }) => {
    requireAdmin(request, "customers");
    const q = query(request);
    const text = (q.get("q") ?? "").trim().toLowerCase();
    const status = q.get("status") ?? "";
    let rows = customersOnly().map(customerRow);
    if (text) {
      const digits = text.replace(/\D/g, "");
      rows = rows.filter((r) => `${r.name} ${r.email} ${r.id}`.toLowerCase().includes(text) || (digits.length >= 4 && r.phone.replace(/\D/g, "").includes(digits)));
    }
    if (status === "blocked") rows = rows.filter((r) => r.blocked);
    if (status === "active") rows = rows.filter((r) => !r.blocked);
    // prototype: biggest spenders first
    const [field, dir] = (q.get("sort") || "spent,desc").split(",");
    const sign = dir === "asc" ? 1 : -1;
    const val = (r: CustomerRow): string | number => (field === "name" ? r.name.toLowerCase() : field === "orders" ? r.orders : field === "spent" ? r.spent : field === "createdAt" ? (r.createdAt ?? "") : (r.last ?? ""));
    rows.sort((a, b) => (val(a) > val(b) ? sign : val(a) < val(b) ? -sign : 0));
    return paged(request, rows);
  }),

  route("admin.customers.get", ({ request, params }) => {
    requireAdmin(request, "customers");
    return ok(customerDetail(findCustomer(params.id)));
  }),

  route("admin.customers.update", async ({ request, params }) => {
    const staff = requireAdmin(request, "customers");
    const u = findCustomer(params.id);
    const b = await body<{ blocked?: boolean; reason?: string; name?: string; lang?: string }>(request);
    if (b.name !== undefined) {
      if (!b.name.trim() || b.name.length > 120) return invalid({ name: "Name should be 1–120 characters" });
      u.name = b.name.trim();
    }
    if (b.lang !== undefined) {
      if (!["en", "zh", "ms"].includes(b.lang)) return invalid({ lang: "Language should be en, zh or ms" });
      u.lang = b.lang as MockUser["lang"];
    }
    if (typeof b.blocked === "boolean") {
      u.status = b.blocked ? "blocked" : "active";
      customerMeta()[u.id] = { blockedReason: b.blocked ? (b.reason?.trim() || null) : null };
      recordAudit(staff, b.blocked ? "customer.block" : "customer.unblock", "customer", u.id, `${b.blocked ? "Blocked" : "Unblocked"} customer ${u.email || u.name}`, b.reason || null);
    } else {
      recordAudit(staff, "customer.update", "customer", u.id, `Updated ${u.name}`);
    }
    persist();
    return ok({ id: u.id, blocked: u.status === "blocked", status: u.status });
  }),

  route("admin.customers.note", async ({ request, params }) => {
    const staff = requireAdmin(request, "customers");
    const u = findCustomer(params.id);
    const { text } = await body<{ text?: string }>(request);
    if (!text?.trim()) return invalid({ text: "Write a note first." });
    // prototype: up to 500 characters, newest note first
    const note = { text: text.trim().slice(0, 500), by: staff.name, at: nowIso() };
    customerNotes()[u.id] = [note, ...(customerNotes()[u.id] ?? [])];
    recordAudit(staff, "customer.note", "customer", u.id, `Customer note: ${u.email || u.name}`, note.text);
    persist();
    return created({ index: 0, ...note, visibleTo: "staff" });
  }),

  route("admin.customers.deleteNote", ({ request, params }) => {
    const staff = requireAdmin(request, "customers");
    const u = findCustomer(params.id);
    const list = customerNotes()[u.id] ?? [];
    const i = Number(params.index);
    if (!Number.isInteger(i) || i < 0 || i >= list.length) return notFound("note", params.index);
    const [removed] = list.splice(i, 1);
    recordAudit(staff, "customer.note.delete", "customer", u.id, `Customer note removed: ${u.email || u.name}`, removed.text);
    persist();
    return noContent();
  }),

  route("admin.customers.wallet", async ({ request, params }) => {
    const staff = requireAdmin(request, "customers");
    const u = findCustomer(params.id);
    const b = await body<{ amount?: number | string; note?: string }>(request);
    const amount = roundRM(Number(b.amount));
    if (!Number.isFinite(amount) || amount === 0) return invalid({ amount: "Enter an amount" });
    if (Math.abs(amount) > 10000) return invalid({ amount: "Amount is too large" });
    if (!b.note?.trim()) return problem(400, "VALIDATION_FAILED", "REASON_REQUIRED", "Add the reason the customer will see.", { note: "Add the reason the customer will see." });
    return idempotent(request, `wallet:${u.id}`, () => {
      const balance = walletBalance(u.id);
      if (amount < 0 && -amount > balance + 0.001) throw rule("INSUFFICIENT_BALANCE", `You can remove up to ${formatRM(balance)}.`);
      const entry = creditWallet(u.id, amount, b.note!.trim(), "ADMIN");
      recordAudit(staff, amount > 0 ? "wallet.credit" : "wallet.debit", "customer", u.id, `Wallet ${amount > 0 ? "+" : "−"}${formatRM(Math.abs(amount))} for ${u.email || u.name}`, b.note!.trim());
      return { status: 201, data: { balance: walletBalance(u.id), txn: toTxn(entry), notified: true } };
    });
  }),

  // ---------------- claims ----------------
  route("admin.claims.list", ({ request }) => {
    requireAdmin(request, "orders");
    const q = query(request);
    const status = q.get("status") || "open";
    const text = (q.get("q") ?? "").trim().toLowerCase();
    ensureClaimDemo();
    let list = [...claims()].sort((a, b) => b.createdAt.localeCompare(a.createdAt)).map(claimView);
    const counts = { open: 0, approved: 0, rejected: 0, all: list.length };
    list.forEach((c) => counts[c.status]++);
    if (status !== "all") list = list.filter((c) => c.status === status);
    if (text) list = list.filter((c) => `${c.id} ${c.orderId} ${c.customer}`.toLowerCase().includes(text));
    return paged(request, list, { counts });
  }),

  route("admin.claims.resolve", async ({ request, params }) => {
    const staff = requireAdmin(request, "orders");
    const c = claims().find((x) => x.id === params.id);
    if (!c) return notFound("claim", params.id);
    if (c.status !== "open") return conflict("ALREADY_RESOLVED", `${c.id} was already ${c.status}.`);
    const b = await body<{ decision?: string; amount?: number; to?: string; settlement?: string; note?: string }>(request);
    const decision = b.decision ?? "";
    // prototype: approved (with a refund) or rejected; the message to the customer is optional
    if (!["approved", "approve", "partial", "rejected", "reject"].includes(decision)) return invalid({ decision: "Decision is approved or rejected" });
    const note = b.note?.trim() || null;
    if (decision === "rejected" || decision === "reject") {
      Object.assign(c, { status: "rejected", refundAmount: 0, reply: note ?? undefined, resolvedAt: nowIso() });
      claimMeta()[c.id] = { refundTo: null, resolvedBy: staff.name };
      recordAudit(staff, "claim.reject", "claim", c.id, `Report ${c.id} rejected`, note);
      persist();
      return ok({ id: c.id, status: c.status, refundAmount: 0, refund: null });
    }
    const order = orders().find((o) => o.id === c.orderId);
    if (!order) return notFound("order", c.orderId);
    // a blank or zero amount refunds what the customer claimed
    const amount = roundRM(Number(b.amount) || c.amount);
    const to = (b.to ?? b.settlement ?? (c.resolution === "original" ? "original" : "wallet")) === "original" ? "original" : "wallet";
    const refund = issueRefund(order, amount, to, `Problem report ${c.id}`);
    Object.assign(c, { status: "approved", refundAmount: amount, reply: note ?? undefined, resolvedAt: nowIso() });
    claimMeta()[c.id] = { refundTo: to, resolvedBy: staff.name };
    recordAudit(staff, "claim.approve", "claim", c.id, `Report ${c.id} approved`, formatRM(amount));
    persist();
    return ok({ id: c.id, status: c.status, refundAmount: amount, refund: { amount: refund.amount, to: refund.to, status: refund.status } });
  }),

  // ---------------- audit ----------------
  route("admin.audit.list", ({ request }) => {
    requireAdmin(request, "settings");
    const q = query(request);
    const staff = (q.get("staff") ?? q.get("actor") ?? "").trim().toLowerCase();
    const entityType = q.get("entityType") ?? "";
    const entityId = q.get("entityId") ?? "";
    const action = (q.get("action") ?? "").trim().toLowerCase();
    const text = (q.get("q") ?? "").trim().toLowerCase();
    const from = q.get("from");
    const to = q.get("to");
    let list = auditLog();
    if (staff) list = list.filter((a) => a.staffId?.toLowerCase() === staff || a.staff.toLowerCase().includes(staff));
    if (entityType) list = list.filter((a) => a.entityType === entityType);
    if (entityId) list = list.filter((a) => a.entityId === entityId);
    if (action) list = list.filter((a) => a.action.toLowerCase().includes(action) || a.actionCode.toLowerCase().startsWith(action));
    if (text) list = list.filter((a) => `${a.action} ${a.detail ?? ""} ${a.staff} ${a.entityId}`.toLowerCase().includes(text));
    if (from) list = list.filter((a) => a.at.slice(0, 10) >= from);
    if (to) list = list.filter((a) => a.at.slice(0, 10) <= to);
    const sort = q.get("sort") ?? "at,desc";
    const sorted = [...list].sort((a, b) => (sort === "at,asc" ? a.at.localeCompare(b.at) : b.at.localeCompare(a.at)));
    return paged(request, sorted);
  }),

  // ---------------- staff ----------------
  route("admin.staff.list", ({ request }) => {
    requireAdmin(request, "settings");
    return ok(staffOnly().map(staffView));
  }),

  route("admin.staff.save", async ({ request, params }) => {
    const me = requireAdmin(request, "settings");
    const b = await body<{ name?: string; email?: string; role?: string; active?: boolean }>(request);
    const fields: Record<string, string> = {};
    if (!b.name?.trim()) fields.name = "Enter a name and a valid e-mail.";
    if (!b.email?.trim() || !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(b.email.trim())) fields.email = "Enter a name and a valid e-mail.";
    const role = roles().find((r) => r.id === b.role);
    if (!role) fields.role = "Pick a role";
    if (Object.keys(fields).length) return invalid(fields);
    const email = b.email!.trim().toLowerCase();
    const taken = users().find((u) => u.email.toLowerCase() === email && u.id !== params.id && u.status !== "deleted");
    if (taken) return conflict("EMAIL_TAKEN", taken.kind === "staff" ? "That e-mail is already a staff member." : "That e-mail belongs to a customer account.");

    if (params.id === "new") {
      if (role!.locked) return invalid({ role: "There is only one owner. Pick another role." });
      const u: MockUser = {
        id: `stf_${nextId("staff", 9100)}`, kind: "staff", name: b.name!.trim(), email, phone: "", lang: "en", status: b.active === false ? "blocked" : "active",
        roleCode: role!.id, role: role!.label, permissions: expandPermissions(role!.permissions), createdAt: nowIso(),
      };
      users().push(u);
      recordAudit(me, "staff.invite", "staff", u.id, `Invited staff ${u.name}`, role!.label);
      persist();
      return created(staffView(u));
    }
    const u = staffOnly().find((s) => s.id === params.id);
    if (!u) return notFound("staff member", params.id);
    if (u.roleCode === "owner" && (b.role !== "owner" || b.active === false)) return conflict("OWNER", "The owner's role can't be changed.");
    if (u.roleCode !== "owner" && role!.locked) return invalid({ role: "There is only one owner. Pick another role." });
    if (u.id === me.id && b.active === false) return conflict("SELF", "You can't deactivate your own account.");
    Object.assign(u, { name: b.name!.trim(), email, roleCode: role!.id, role: role!.label, permissions: role!.locked ? ["*"] : expandPermissions(role!.permissions) });
    if (typeof b.active === "boolean") u.status = b.active ? "active" : "blocked";
    recordAudit(me, "staff.update", "staff", u.id, `Updated staff ${u.name}`, role!.label);
    persist();
    return ok(staffView(u));
  }),

  route("admin.staff.delete", ({ request, params }) => {
    const me = requireAdmin(request, "settings");
    const u = staffOnly().find((s) => s.id === params.id);
    if (!u) return notFound("staff member", params.id);
    if (u.roleCode === "owner") return conflict("OWNER", "The owner can't be removed.");
    if (u.id === me.id) return conflict("SELF", "You can't remove yourself.");
    u.status = "deleted";
    recordAudit(me, "staff.remove", "staff", u.id, `Removed staff ${u.name}`);
    persist();
    return noContent();
  }),

  // ---------------- roles ----------------
  route("admin.roles.list", ({ request }) => {
    requireAdmin(request, "settings");
    return ok({ permissions: PERMISSIONS, roles: roles().map(roleView) });
  }),

  route("admin.roles.save", async ({ request, params }) => {
    const me = requireAdmin(request, "settings");
    const b = await body<{ label?: string; permissions?: string[]; copyFrom?: string }>(request);
    const label = b.label?.trim();
    if (label !== undefined && (label.length < 1 || label.length > 30)) return invalid({ label: label.length ? "Role names are up to 30 characters." : "Give the role a name." });
    const clash = (id: string) => label && roles().some((r) => r.id !== id && r.label.toLowerCase() === label.toLowerCase());
    const perms = (b.permissions ?? []).filter((p) => PERM_IDS.includes(p));

    if (params.id === "new") {
      if (!label) return invalid({ label: "Give the role a name." });
      if (clash("")) return conflict("NAME_TAKEN", `“${label}” already exists.`);
      const source = b.copyFrom ? roles().find((r) => r.id === b.copyFrom) : null;
      if (b.copyFrom && !source) return invalid({ copyFrom: "That role doesn't exist" });
      let id = slugify(label) || "role";
      for (let n = 2; roles().some((r) => r.id === id); n++) id = `${slugify(label) || "role"}-${n}`;
      const r: RoleRecord = { id, label, permissions: source ? (source.locked ? [...PERM_IDS] : [...source.permissions]) : perms, locked: false };
      roles().push(r);
      recordAudit(me, "role.create", "role", r.id, `Role added: ${r.label}`);
      persist();
      return created(roleView(r));
    }
    const r = roles().find((x) => x.id === params.id);
    if (!r) return notFound("role", params.id);
    if (r.locked) return problem(403, "FORBIDDEN", "LOCKED", "The Owner role always has full access.");
    if (clash(r.id)) return conflict("NAME_TAKEN", `“${label}” already exists.`);
    if (label && label !== r.label) {
      r.label = label;
      recordAudit(me, "role.rename", "role", r.id, `Role renamed: ${label}`);
    }
    if (b.permissions) {
      r.permissions = perms;
      recordAudit(me, "role.update", "role", r.id, "Permissions changed", `${r.label}: ${perms.length}`);
    }
    syncRole(r);
    persist();
    return ok(roleView(r));
  }),

  route("admin.roles.delete", ({ request, params }) => {
    const me = requireAdmin(request, "settings");
    const i = roles().findIndex((x) => x.id === params.id);
    if (i < 0) return notFound("role", params.id);
    const r = roles()[i];
    if (r.locked) return problem(403, "FORBIDDEN", "LOCKED", "The Owner role can't be deleted.");
    const n = staffOnly().filter((s) => s.roleCode === r.id).length;
    if (n) return conflict("IN_USE", `${n} staff member(s) still have the ${r.label} role. Change their role first.`);
    roles().splice(i, 1);
    recordAudit(me, "role.delete", "role", r.id, `Role deleted: ${r.label}`);
    persist();
    return noContent();
  }),

  // ---------------- notifications ----------------
  route("notifications.send", async ({ request }) => {
    const me = requireAdmin(request, "marketing");
    const b = await body<{ userId?: string; type?: string; template?: string; channels?: string[]; data?: Record<string, unknown> }>(request);
    const fields: Record<string, string> = {};
    if (!b.userId) fields.userId = "Choose a customer";
    if (!["order", "promo", "stock", "wallet", "review"].includes(b.type ?? "")) fields.type = "type must be order, promo, stock, wallet or review";
    if (!b.template?.trim()) fields.template = "Choose a template";
    const channels = b.channels ?? ["push"];
    if (!channels.length || channels.some((c) => !["push", "email", "sms", "whatsapp"].includes(c))) fields.channels = "Pick at least one channel";
    if (Object.keys(fields).length) return invalid(fields);
    const u = customersOnly().find((x) => x.id === b.userId);
    if (!u) return notFound("customer", b.userId);
    const ids = channels.map(() => `msg_${nextId("message")}`);
    // deliver to the customer's bell (area C's notifications); wallet/review map onto C's types
    const tpl = NOTIFICATION_TEMPLATES.find((x) => x.id === b.template);
    const data = Object.fromEntries(Object.entries(b.data ?? {}).map(([k, v]) => [k, String(v ?? "")]));
    const type = b.type === "order" || b.type === "stock" ? b.type : b.type === "wallet" ? "order" : "promo";
    pushNotification(u.id, {
      type,
      title: tpl ? fillTemplate(tpl.title, data) : String(b.template),
      body: tpl ? fillTemplate(tpl.body, data) : "",
      orderId: typeof data.orderId === "string" && data.orderId ? data.orderId : null,
      link: typeof data.orderId === "string" && data.orderId ? `/account/orders/${data.orderId}` : null,
    });
    recordAudit(me, "notification.send", "customer", u.id, `Sent “${b.template}” to ${u.name}`, channels.join(", "));
    return ok({ queued: true, ids }, { status: 202 });
  }),
];
