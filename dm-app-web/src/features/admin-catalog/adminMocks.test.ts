/* Smoke test of area E's mock endpoints through the real client (MSW in node). */
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { setupServer } from "msw/node";
import { api, apiPage } from "@/api/client";
import { sessionStore } from "@/api/session";
import { isApiError } from "@/api/errors";
import { handlers as catalog } from "@/mocks/handlers/admin-catalog";
import { handlers as marketing } from "@/mocks/handlers/admin-marketing";
import { handlers as content } from "@/mocks/handlers/admin-content";
import { issueSession, users } from "@/mocks/shared";
import { CSV_TEMPLATE } from "./lib/csv";
import type { AdminProduct, AdminProductRow, BulkResult, DeliverySettings, ImportResult, PromotionAdmin } from "./types";

const server = setupServer(...catalog, ...marketing, ...content);
beforeAll(() => {
  server.listen();
  sessionStore.set(issueSession(users().find((u) => u.email === "admin@dailymarket.com.my")!));
});
afterAll(() => server.close());

const fail = async (p: Promise<unknown>) => {
  try {
    await p;
  } catch (e) {
    if (isApiError(e)) return e;
  }
  throw new Error("expected an ApiError");
};

describe("admin catalogue mocks", () => {
  it("lists, filters and edits products", async () => {
    const page = await apiPage<AdminProductRow>("admin.products.list", { query: { flag: "deal", pageSize: 5 } });
    expect(page.items.length).toBeGreaterThan(0);
    expect(page.items.every((p) => p.compareAt)).toBe(true);
    const id = page.items[0].id;
    const detail = await apiPage<AdminProduct>("admin.products.list", { query: { ids: id, detail: true } });
    const p = detail.items[0];
    const saved = await api<AdminProduct>("admin.products.save", { params: { id }, body: { ...p, name: `${p.name} (edited)` } });
    expect(saved.name).toMatch(/edited/);
    const bad = await fail(api("admin.products.save", { params: { id }, body: { ...p, variants: [{ ...p.variants[0], price: 0 }] } }));
    expect(bad.fields["variants.0.price"]).toMatch(/price must be more than 0/);
    const edited = await apiPage<AdminProductRow>("admin.products.list", { query: { source: "edited", pageSize: 100 } });
    expect(edited.items.map((x) => x.id)).toContain(id);
  });

  it("expands a weighed product's price points into 50 g sizes", async () => {
    const { items } = await apiPage<AdminProduct>("admin.products.list", { query: { detail: true, pageSize: 200 } });
    const p = items.find((x) => x.weighed)!;
    expect(p.weightPoints?.length).toBeGreaterThan(0);
    const saved = await api<AdminProduct>("admin.products.save", {
      params: { id: p.id },
      body: { ...p, maxOptions: 4, variants: [{ id: "", label: "500 g", grams: 500, price: 20, stock: 9 }, { id: "", label: "650 g", grams: 650, price: 24, stock: 3 }] },
    });
    expect(saved.variants.map((v) => [v.label, v.price, v.stock])).toEqual([["500 g", 20, 9], ["550 g", 21.4, 9], ["600 g", 22.8, 9], ["650 g", 24, 3]]);
    expect(saved.weightPoints?.map((w) => w.g)).toEqual([500, 650]);
  });

  it("refuses to delete demo products in bulk", async () => {
    const { items } = await apiPage<AdminProductRow>("admin.products.list", { query: { source: "demo", pageSize: 1 } });
    const d = await api<BulkResult>("admin.products.bulk", { body: { action: "delete", ids: [items[0].id] } });
    expect(d.failed[0]?.reason).toBe("BUILT_IN");
  });

  it("saves prototype promotions (buy X get Y, spend threshold)", async () => {
    const p = await api<PromotionAdmin>("admin.promotions.save", { params: { id: "new" }, body: { name: "Buy 2 get 1 kembung", type: "bxgy", category: "", productIds: ["kembung"], value: 0, min: 0, buy: 2, get: 1, startsAt: "", endsAt: "", active: true } });
    expect(p).toMatchObject({ type: "bxgy", buy: 2, get: 1, productIds: ["kembung"], startsAt: "", endsAt: "", state: "live" });
    const e = await fail(api("admin.promotions.save", { params: { id: "new" }, body: { name: "x", type: "percent", category: "", productIds: [], value: 10 } }));
    expect(e.fields.category).toBe("Choose a category or products for % off.");
  });

  it("imports the CSV template", async () => {
    const r = await api<ImportResult>("admin.products.bulkImport", { body: { csv: CSV_TEMPLATE, updateExisting: true } });
    expect(r.failed).toEqual([]);
    expect(r.created + r.updated).toBe(2);
  });

  it("rejects overlapping delivery zones", async () => {
    const s = await api<DeliverySettings>("admin.delivery.get");
    const zones = s.zones.map((z, i) => (i === 1 ? { ...z, ranges: [...z.ranges, [50500, 50600] as [number, number]] } : z));
    const e = await fail(api("admin.delivery.save", { body: { ...s, zones } }));
    expect(e.fields.zones).toMatch(/both cover 50500–50600/);
    const ok = await api<DeliverySettings>("admin.delivery.save", { body: { ...s, windowDays: 30 } });
    expect(ok.windowDays).toBe(30);
  });

  it("reorders banners and blocks taken coupon codes", async () => {
    await api("admin.banners.reorder", { body: { order: ["newbie10", "fresh-catch", "weekly-deals"] } });
    const list = await api<{ id: string }[]>("admin.banners.list");
    expect(list.map((b) => b.id)).toEqual(["newbie10", "fresh-catch", "weekly-deals"]);
    const e = await fail(api("admin.coupons.save", { params: { code: "SAVE10" }, body: { isNew: true } }));
    expect(e.reason).toBe("CODE_TAKEN");
  });
});
