/* Mock handlers: wishlist.get, wishlist.toggle. */
import type { RequestHandler } from "msw";
import { defineSlice, persist } from "../db";
import { body, lang, notFound, ok, requireCustomer, route } from "../http";
import { findProduct, toSummary } from "../shared";

/** Saved products: customer id → product slugs (newest last). */
export const wishlists = defineSlice<Record<string, string[]>>("wishlists", () => ({
  usr_1001: ["seven-star-grouper", "tiger-prawns", "salmon-fillet"],
}));

export const handlers: RequestHandler[] = [
  route("wishlist.get", ({ request }) => {
    const user = requireCustomer(request);
    const l = lang(request);
    const items = (wishlists()[user.id] ?? [])
      .map((id) => findProduct(id))
      .filter((p) => !!p && (!p.status || p.status === "active"))
      .map((p) => toSummary(p!, l)); // in the order they were saved, like the prototype
    return ok(items);
  }),

  route("wishlist.toggle", async ({ request, params }) => {
    const user = requireCustomer(request);
    const id = String(params.productId);
    if (!findProduct(id)) return notFound("Product", id);
    const { saved } = await body<{ saved?: boolean }>(request);
    const all = wishlists();
    const mine = all[user.id] ?? [];
    const next = saved ?? !mine.includes(id);
    all[user.id] = next ? [...mine.filter((x) => x !== id), id] : mine.filter((x) => x !== id);
    persist();
    return ok({ productId: id, saved: next });
  }),
];
