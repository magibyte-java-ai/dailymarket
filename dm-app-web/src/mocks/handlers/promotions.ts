/* Mock handlers: promos.list, catalog.promotions. */
import type { RequestHandler } from "msw";
import type { Promo } from "@/api/types";
import type { AutoPromotion } from "@/features/catalog/types";
import { currentUser, ok, query, route } from "../http";
import { coupons, promotions, type CouponRecord, type PromotionRecord } from "../shared-commerce";

const endOfDay = (d: string) => (/^\d{4}-\d{2}-\d{2}$/.test(d) ? `${d}T23:59:59+08:00` : d);

/** A coupon as the shopper sees it: uses left for them and its state. */
export function promoView(c: CouponRecord, who: string, now = Date.now()): Promo {
  const used = c.usage[who] ?? 0;
  // per-shopper limit (falls back to the total when not set), like checkout's coupon rules
  const max = c.perCustomer ?? c.maxUses;
  const remaining = Math.max(0, max - used);
  const expired = !!c.expiresAt && new Date(endOfDay(c.expiresAt)).getTime() < now;
  const upcoming = !!c.startsAt && new Date(c.startsAt).getTime() > now;
  const state: Promo["state"] = expired ? "expired" : upcoming ? "upcoming" : remaining <= 0 ? "used" : "active";
  const type = (String(c.type) === "freeship" ? "shipping" : c.type) as Promo["type"];
  return { code: c.code, title: c.title, label: c.label, type, value: c.value, min: c.min, maxUses: max, used, remaining, expiresAt: c.expiresAt, state };
}

/** Automatic promotions running now (active and inside their dates). */
export function runningPromotions(now = Date.now()): PromotionRecord[] {
  return promotions().filter(
    (p) => p.active && (!p.startsAt || new Date(p.startsAt).getTime() <= now) && (!p.endsAt || new Date(endOfDay(p.endsAt)).getTime() >= now),
  );
}

export function autoPromotionView(p: PromotionRecord): AutoPromotion {
  return {
    id: p.id, name: p.name, type: p.type, value: p.value,
    category: p.categories[0], categories: p.categories, productIds: p.products,
    startsAt: p.startsAt, endsAt: p.endsAt, badge: p.badge,
    ...(p.type === "bogo" ? { buy: 1, get: 1 } : p.type === "bxgy" ? { buy: p.buy ?? 1, get: p.get ?? 1 } : {}),
  };
}

export const handlers: RequestHandler[] = [
  route("promos.list", ({ request }) => {
    const user = currentUser(request);
    const who = user?.kind === "customer" ? user.id : "guest";
    const filter = query(request).get("state");
    let list = coupons().filter((c) => c.active).map((c) => promoView(c, who));
    if (filter === "active") list = list.filter((p) => p.state === "active");
    else if (filter === "used-up" || filter === "used") list = list.filter((p) => p.state === "used");
    else if (filter === "expired") list = list.filter((p) => p.state === "expired");
    const rank: Record<Promo["state"], number> = { active: 0, upcoming: 1, used: 2, expired: 3 };
    return ok(list.sort((a, b) => rank[a.state] - rank[b.state]));
  }),

  route("catalog.promotions", () => ok(runningPromotions().map(autoPromotionView))),
];
