import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { setupServer } from "msw/node";
import { handlers as adminOrders } from "@/mocks/handlers/admin-orders";
import { auditLog, handlers as adminPeople, recordAudit } from "@/mocks/handlers/admin-people";
import { issueSession, orders, users } from "@/mocks/shared";
import type { AdminOrderRow, BulkResult } from "./types";

/* Smoke tests for the admin operations mock API: the rules the UI relies on. */
const server = setupServer(...adminOrders, ...adminPeople);
beforeAll(() => server.listen());
afterAll(() => server.close());

const base = `${location.origin}/v1`;
const token = () => issueSession(users().find((u) => u.email === "admin@dailymarket.com.my")!).token;
const packerToken = () => issueSession(users().find((u) => u.email === "packer@dailymarket.com.my")!).token;

async function call<T>(method: string, path: string, body?: unknown, extra: Record<string, string> = {}, auth = token()) {
  const res = await fetch(`${base}${path}`, {
    method, headers: { Authorization: `Bearer ${auth}`, "Content-Type": "application/json", ...extra }, body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let json: { data?: T; meta?: { total: number }; reason?: string } = {};
  try { json = JSON.parse(text); } catch { /* csv */ }
  return { status: res.status, json, text, headers: res.headers };
}

describe("admin operations mock API", () => {
  it("lists orders with lagging info and filters by stage", async () => {
    const r = await call<AdminOrderRow[]>("GET", "/admin/orders?stage=in_transit");
    expect(r.status).toBe(200);
    expect(r.json.data!.every((o) => o.status === "in_transit")).toBe(true);
    expect(typeof r.json.data![0].hoursInStage).toBe("number");
  });

  it("enforces the state machine (409 BAD_TRANSITION)", async () => {
    const r = await call("PATCH", "/admin/orders/DM-888803/status", { status: "delivered" });
    expect(r.status).toBe(409);
    expect(r.json.reason).toBe("BAD_TRANSITION");
  });

  it("locks packing adjustments from in_transit (409 LOCKED)", async () => {
    const r = await call("POST", "/admin/orders/DM-888802/adjustments", { items: [{ index: 0, outcome: "unavailable" }] });
    expect(r.status).toBe(409);
    expect(r.json.reason).toBe("LOCKED");
  });

  it("refuses refunds over what was paid (422 OVER_REFUND) and replays idempotent refunds", async () => {
    const over = await call("POST", "/admin/orders/DM-888805/refunds", { amount: 99999, to: "original", reason: "Test" }, { "Idempotency-Key": "k-over" });
    expect(over.status).toBe(422);
    expect(over.json.reason).toBe("OVER_REFUND");
    const a = await call<{ id: string }>("POST", "/admin/orders/DM-888805/refunds", { amount: 1, to: "wallet", reason: "Goodwill" }, { "Idempotency-Key": "k-1" });
    const b = await call<{ id: string }>("POST", "/admin/orders/DM-888805/refunds", { amount: 1, to: "wallet", reason: "Goodwill" }, { "Idempotency-Key": "k-1" });
    expect(a.status).toBe(201);
    expect(b.json.data!.id).toBe(a.json.data!.id);
    expect(orders().find((o) => o.id === "DM-888805")!.refunds!.length).toBe(1);
    expect(auditLog()[0].actionCode).toBe("order.refund");
  });

  it("applies bulk status changes and reports failures by row", async () => {
    const r = await call<BulkResult>("POST", "/admin/orders/bulk-status", { ids: ["DM-888806", "DM-888801"], status: "in_transit" });
    expect(r.json.data).toMatchObject({ requested: 2, succeeded: 1 });
    expect(r.json.data!.errors[0]).toMatchObject({ index: 1, id: "DM-888801", code: "BAD_TRANSITION" });
  });

  it("lists open claims, approves one with a refund to the wallet and rejects another without a message", async () => {
    const list = await call<{ id: string; amount: number; status: string }[]>("GET", "/admin/claims?status=open");
    expect(list.json.data!.length).toBeGreaterThan(1);
    const [c, d] = list.json.data!;
    const r = await call<{ status: string; refundAmount: number }>("PATCH", `/admin/claims/${c.id}`, { decision: "approved", amount: 1, to: "wallet", note: "Sorry!" });
    expect(r.json.data).toMatchObject({ status: "approved", refundAmount: 1 });
    expect(auditLog()[0].action).toBe(`Report ${c.id} approved`);
    const again = await call("PATCH", `/admin/claims/${c.id}`, { decision: "rejected" });
    expect(again.status).toBe(409);
    const rej = await call<{ status: string }>("PATCH", `/admin/claims/${d.id}`, { decision: "rejected" });
    expect(rej.json.data).toMatchObject({ status: "rejected" });
  });

  it("uses the prototype's roles: the Packer only has orders", async () => {
    const roles = await call<{ permissions: { id: string }[]; roles: { id: string; permissions: string[] }[] }>("GET", "/admin/roles");
    expect(roles.json.data!.permissions.map((p) => p.id)).toEqual(["orders", "catalog", "marketing", "customers", "reports", "settings"]);
    expect(roles.json.data!.roles.find((r) => r.id === "packer")!.permissions).toEqual(["orders"]);
    expect(users().find((u) => u.email === "packer@dailymarket.com.my")!.permissions).toEqual(["orders"]);
  });

  it("accepts the object form of recordAudit used by other areas", () => {
    recordAudit({ staff: { id: "stf_9001", name: "Aina Rahman" }, action: "Saved product wild-grouper", detail: "price" });
    expect(auditLog()[0]).toMatchObject({ staff: "Aina Rahman", action: "Saved product wild-grouper", detail: "price" });
  });

  it("checks staff permissions", async () => {
    const r = await call("GET", "/admin/customers", undefined, {}, packerToken());
    expect(r.status).toBe(403);
  });

  it("exports the prototype's CSV columns with its download filename", async () => {
    const r = await call("GET", "/admin/reports/orders/export?days=30");
    expect(r.headers.get("Content-Disposition")).toContain('filename="dailymarket-orders-last-30-days.csv"');
    expect(r.text.replace(/^\ufeff/, "").split("\n")[0]).toBe("order_id,date,status,customer,items,subtotal,discount,sst,shipping,total,refunded,payment");
    const p = await call("GET", "/admin/reports/products/export?days=30");
    expect(p.text.replace(/^\ufeff/, "").split("\n")[0]).toBe("product_id,name,qty,sales");
  });

  it("writes audit lines like the prototype", async () => {
    await call("POST", "/admin/orders/DM-888805/notes", { text: "Extra ice" });
    expect(auditLog()[0]).toMatchObject({ action: "Note on DM-888805", detail: "Extra ice" });
  });
});
