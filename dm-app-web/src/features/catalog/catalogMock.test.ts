import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { setupServer } from "msw/node";
import type { Category, ProductSummary, Promo } from "@/api/types";
import { handlers as catalog } from "@/mocks/handlers/catalog";
import { handlers as content } from "@/mocks/handlers/content";
import { handlers as promotions } from "@/mocks/handlers/promotions";
import { handlers as stock } from "@/mocks/handlers/stock";
import { handlers as wishlist } from "@/mocks/handlers/wishlist";
import { issueSession, users } from "@/mocks/shared";

/* Smoke tests for the catalogue mock API (shapes from prototype/js/api-spec.js). */
const server = setupServer(...catalog, ...content, ...promotions, ...stock, ...wishlist);
beforeAll(() => server.listen());
afterAll(() => server.close());

const base = `${location.origin}/v1`;
const get = async <T>(path: string, headers: Record<string, string> = {}) => {
  const res = await fetch(`${base}${path}`, { headers });
  return { status: res.status, body: (await res.json()) as { data: T; meta?: { total: number; page: number; pageSize: number } } };
};

describe("catalogue mock API", () => {
  it("lists categories with subcategory counts", async () => {
    const { body } = await get<Category[]>("/categories");
    const fish = body.data.find((c) => c.id === "fish")!;
    expect(fish.subcategories.length).toBeGreaterThan(0);
    expect(typeof fish.subcategories[0].productCount).toBe("number");
  });

  it("filters, sorts and pages products", async () => {
    const deals = await get<ProductSummary[]>("/products?category=deals&sort=price-asc&pageSize=5");
    expect(deals.body.data.every((p) => !!p.compareAt)).toBe(true);
    const prices = deals.body.data.map((p) => p.price);
    expect(prices).toEqual([...prices].sort((a, b) => a - b));
    expect(deals.body.meta?.pageSize).toBe(5);

    const fish = await get<ProductSummary[]>("/products?category=fish&inStock=true&pageSize=100");
    expect(fish.body.data.every((p) => p.category === "fish" && p.inStock)).toBe(true);
  });

  it("searches in any language and suggests terms", async () => {
    const res = await get<ProductSummary[]>("/search?q=salmon");
    expect(res.body.meta!.total).toBeGreaterThan(0);
    const none = await get<ProductSummary[]>("/search?q=zzzz");
    expect(none.body.meta!.total).toBe(0);
    const sug = await get<{ terms: string[]; popular: string[] }>("/search/suggestions?q=sal");
    expect(sug.body.data.terms.some((x) => /salmon/i.test(x))).toBe(true);
    expect(sug.body.data.popular.length).toBeGreaterThan(0);
  });

  it("serves banners, FAQ, pages (with aliases) and contact tickets", async () => {
    expect((await get<unknown[]>("/banners")).body.data.length).toBeGreaterThan(0);
    expect((await get<unknown[]>("/faq")).body.data.length).toBeGreaterThan(0);
    expect((await get<{ slug: string }>("/pages/refunds")).body.data.slug).toBe("returns");
    expect((await get<unknown>("/pages/nope")).status).toBe(404);
    const bad = await fetch(`${base}/contact`, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ name: "", email: "x", message: "hi" }) });
    expect(bad.status).toBe(400);
    const good = await fetch(`${base}/contact`, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ name: "Aina", email: "aina@example.com", message: "Do you deliver to Cyberjaya?" }) });
    expect(good.status).toBe(202);
    expect(((await good.json()) as { data: { ticketId: string } }).data.ticketId).toMatch(/^CS-\d{8}-\d{4}$/);
  });

  it("lists promo codes and automatic promotions", async () => {
    const codes = await get<Promo[]>("/promotions");
    expect(codes.body.data.some((c) => c.state === "active")).toBe(true);
    const auto = await get<{ id: string; categories: string[] }[]>("/promotions/automatic");
    expect(Array.isArray(auto.body.data)).toBe(true);
  });

  it("toggles the wishlist and stock alerts for customers only", async () => {
    const { token } = issueSession(users().find((u) => u.kind === "customer")!);
    const h = { Authorization: `Bearer ${token}`, "Content-Type": "application/json" };
    expect((await get("/wishlist")).status).toBe(401);
    const save = await fetch(`${base}/wishlist/sea-bass`, { method: "PUT", headers: h, body: JSON.stringify({ saved: true }) });
    expect(((await save.json()) as { data: { saved: boolean } }).data.saved).toBe(true);
    // in the order saved (like the prototype), so the new item is last
    expect((await get<ProductSummary[]>("/wishlist", h)).body.data.at(-1)?.id).toBe("sea-bass");
    await fetch(`${base}/wishlist/sea-bass`, { method: "PUT", headers: h, body: JSON.stringify({ saved: false }) });
    expect((await get<ProductSummary[]>("/wishlist", h)).body.data.some((p) => p.id === "sea-bass")).toBe(false);

    const all = (await get<ProductSummary[]>("/products?pageSize=100")).body.data;
    const out = all.find((p) => !p.inStock);
    const inStock = all.find((p) => p.inStock)!;
    expect((await fetch(`${base}/products/${inStock.id}/stock-alerts`, { method: "POST", headers: h, body: "{}" })).status).toBe(422);
    if (out) {
      expect((await fetch(`${base}/products/${out.id}/stock-alerts`, { method: "POST", headers: h, body: "{}" })).status).toBe(201);
      expect((await get<{ stockAlert: boolean }>(`/products/${out.id}`, h)).body.data.stockAlert).toBe(true);
      expect((await fetch(`${base}/products/${out.id}/stock-alerts`, { method: "DELETE", headers: h })).status).toBe(204);
    }
  });
});
