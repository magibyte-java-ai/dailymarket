/* Mock handlers: stock.notify, stock.unnotify. */
import type { RequestHandler } from "msw";
import { defineSlice, persist } from "../db";
import { created, noContent, notFound, requireCustomer, route, rule } from "../http";
import { findProduct, isInStock } from "../shared";

/** Back-in-stock alerts: customer id → product slugs. Admin inventory can read stockAlertSubscribers(). */
export const stockAlerts = defineSlice<Record<string, string[]>>("stockAlerts", () => ({}));

export const hasStockAlert = (customerId: string, productId: string) => (stockAlerts()[customerId] ?? []).includes(productId);

/** Customers waiting for a product (for admin.inventory "waiting" and alertsSent). */
export const stockAlertSubscribers = (productId: string) =>
  Object.entries(stockAlerts()).filter(([, ids]) => ids.includes(productId)).map(([customerId]) => customerId);

/** Clears the alerts for a product once it's back in stock (call after a restock); returns how many were "sent". */
export function sendStockAlerts(productId: string): number {
  const who = stockAlertSubscribers(productId);
  for (const id of who) stockAlerts()[id] = stockAlerts()[id].filter((x) => x !== productId);
  if (who.length) persist();
  return who.length;
}

export const handlers: RequestHandler[] = [
  route("stock.notify", ({ request, params }) => {
    const user = requireCustomer(request);
    const p = findProduct(String(params.id));
    if (!p) return notFound("Product", params.id);
    if (isInStock(p)) return rule("IN_STOCK", "Good news: this item is in stock now.");
    const all = stockAlerts();
    const mine = all[user.id] ?? [];
    if (!mine.includes(p.id)) all[user.id] = [...mine, p.id];
    persist();
    return created({ productId: p.id, subscribed: true });
  }),

  route("stock.unnotify", ({ request, params }) => {
    const user = requireCustomer(request);
    const all = stockAlerts();
    all[user.id] = (all[user.id] ?? []).filter((x) => x !== String(params.id));
    persist();
    return noContent();
  }),
];
