/* Mock handlers: admin.promotions.*, admin.coupons.*, admin.banners.*. */
import type { RequestHandler } from "msw";
import type { Banner } from "@/api/types";
import { applyOrder, renumber } from "@/features/admin-catalog/lib/reorder";
import { uniqueId } from "@/features/admin-catalog/lib/product";
import type { BannerInput, CouponAdmin, CouponInput, PromotionAdmin, PromotionInput } from "@/features/admin-catalog/types";
import commerceSeed from "../seed/commerce.json";
import { persist } from "../db";
import { body, conflict, created, invalid, noContent, notFound, ok, requireAdmin, route } from "../http";
import { categories } from "../shared";
import { banners, bannerThemes, coupons, promotions, type CouponRecord, type PromotionRecord } from "../shared-commerce";
import { audit } from "./admin-catalog";

const DATE = /^\d{4}-\d{2}-\d{2}/;
const today = () => new Date().toISOString().slice(0, 10);
const endOfDay = (d: string) => (/^\d{4}-\d{2}-\d{2}$/.test(d) ? `${d}T23:59:59+08:00` : d);
const startOfDay = (d: string) => (/^\d{4}-\d{2}-\d{2}$/.test(d) ? `${d}T00:00:00+08:00` : d);

// ---------------------------------------------------------------- promotions
/**
 * The shared promotions slice stores products/categories lists (pricing-rules reads them). The prototype's admin API
 * sends { type: percent | bxgy | threshold, category, productIds, value, min, buy, get }; buy/get/min ride along on the
 * record (pricing-rules already prices bxgy and threshold). Blank dates are stored as open-ended ISO times so the cart's
 * date check works; the view turns them back into "".
 */
type AdminPromotionRecord = Omit<PromotionRecord, "type"> & { type: PromotionRecord["type"] | "bxgy" | "threshold"; buy?: number; get?: number; min?: number };
const promoRecords = () => promotions() as unknown as AdminPromotionRecord[];
const OPEN_START = "2000-01-01T00:00:00+08:00";
const OPEN_END = "2099-12-31T23:59:59+08:00";
const dateOnly = (d: string | undefined) => (!d || d === OPEN_START || d === OPEN_END ? "" : d.slice(0, 10));

function promotionView(p: AdminPromotionRecord, now = Date.now()): PromotionAdmin {
  const started = !p.startsAt || new Date(startOfDay(p.startsAt)).getTime() <= now;
  const ended = !!p.endsAt && new Date(endOfDay(p.endsAt)).getTime() < now;
  const legacyType = p.type === "fixed" || p.type === "bogo" ? p.type : undefined;
  return {
    id: p.id, name: p.name,
    type: p.type === "bogo" ? "bxgy" : p.type === "fixed" ? "percent" : p.type,
    legacyType,
    category: p.categories[0] ?? "", productIds: p.products, value: p.value, min: p.min ?? 0,
    buy: p.type === "bogo" ? 1 : (p.buy ?? 1), get: p.type === "bogo" ? Math.max(1, p.value) : (p.get ?? 1),
    startsAt: dateOnly(p.startsAt), endsAt: dateOnly(p.endsAt), active: p.active,
    state: !p.active ? "off" : ended ? "ended" : started ? "live" : "scheduled",
  };
}

/** Prototype submitOps "promotion" checks. */
function validatePromotion(p: Partial<PromotionInput>): Record<string, string> {
  const e: Record<string, string> = {};
  if (!p.name?.trim()) e.name = "Give the promotion a name.";
  if (!["percent", "bxgy", "threshold"].includes(String(p.type))) e.type = "Choose a type.";
  const ids = p.productIds ?? [];
  if (p.type === "percent" && !p.category && !ids.length) e.category = "Choose a category or products for % off.";
  if (p.type === "bxgy" && !ids.length) e.productIds = "Enter the product ID for Buy X get Y.";
  if (p.category && !categories().some((c) => c.id === p.category)) e.category = `Unknown category: ${p.category}.`;
  if (p.startsAt && !DATE.test(p.startsAt)) e.startsAt = "Choose a start date.";
  if (p.endsAt && !DATE.test(p.endsAt)) e.endsAt = "Choose an end date.";
  if (p.startsAt && p.endsAt && p.endsAt.slice(0, 10) < p.startsAt.slice(0, 10)) e.endsAt = "End date must be after the start date.";
  return e;
}

// ---------------------------------------------------------------- coupons
const SEED_COUPONS = new Set(Object.keys((commerceSeed as unknown as { coupons: Record<string, unknown> }).coupons));
const couponType = (t: string): CouponInput["type"] => (t === "freeship" ? "shipping" : (t as CouponInput["type"]));
/** No total limit in the prototype: coupons added in admin get a very high total (uses are limited per customer). */
const NO_TOTAL_LIMIT = 100000;

function couponView(c: CouponRecord, now = Date.now()): CouponAdmin {
  const used = Object.values(c.usage ?? {}).reduce((s, n) => s + n, 0);
  const max = c.perCustomer ?? c.maxUses;
  const expired = !!c.expiresAt && new Date(endOfDay(c.expiresAt)).getTime() < now;
  const upcoming = !!c.startsAt && new Date(startOfDay(c.startsAt)).getTime() > now;
  return {
    code: c.code, title: c.title, label: c.label, type: couponType(c.type), value: c.value, min: c.min, maxUses: max, expiresAt: c.expiresAt, used,
    state: c.active === false ? "off" : expired ? "expired" : upcoming ? "upcoming" : used >= max ? "used-up" : "active",
    custom: !SEED_COUPONS.has(c.code),
  };
}

/** Same rules as the coupon form (prototype submitCoupon). `maxUses` = uses per customer. */
export function validateCoupon(code: string, v: Partial<CouponInput>, isNew: boolean): Record<string, string> {
  const e: Record<string, string> = {};
  if (!/^[A-Z0-9]{4,15}$/.test(code)) e.code = "4–15 letters or numbers, no spaces.";
  if (!v.title?.trim()) e.title = "Title is required.";
  if (!v.label?.trim()) e.label = "Description is required.";
  const type = couponType(String(v.type));
  const val = Number(v.value);
  const min = Number(v.min ?? 0);
  if (!["percent", "fixed", "shipping"].includes(type)) e.type = "Choose a discount type.";
  if (type === "percent" && !(Number.isInteger(val) && val >= 1 && val <= 90)) e.value = "Percentage must be a whole number from 1 to 90.";
  if (type === "fixed" && !(val > 0)) e.value = "Amount must be more than 0.";
  if (!(min >= 0)) e.min = "Minimum spend must be 0 or more.";
  if (type === "fixed" && val > 0 && min > 0 && val >= min) e.value = "Amount off should be less than the minimum spend.";
  const max = Number(v.maxUses);
  if (!(Number.isInteger(max) && max >= 1 && max <= 99)) e.maxUses = "Uses per customer must be 1–99.";
  if (!v.expiresAt || !DATE.test(v.expiresAt)) e.expiresAt = "Choose an expiry date.";
  else if (isNew && v.expiresAt.slice(0, 10) < today()) e.expiresAt = "Expiry date can't be in the past.";
  return e;
}

// ---------------------------------------------------------------- banners
const sortedBanners = () => [...banners()].sort((a, b) => (a.sort ?? 0) - (b.sort ?? 0));

function validateBanner(v: Partial<BannerInput>): Record<string, string> {
  const e: Record<string, string> = {};
  if (!v.title?.trim()) e.title = "Headline is required.";
  else if (v.title.length > 60) e.title = "Up to 60 characters.";
  if ((v.text ?? "").length > 120) e.text = "Up to 120 characters.";
  if ((v.cta ?? "").length > 24) e.cta = "Up to 24 characters.";
  if (v.cta?.trim() && !v.href?.trim()) e.href = "Add a link for the button.";
  if (v.href?.trim() && !/^(\/|https?:\/\/)/.test(v.href.trim())) e.href = "Use a page link starting with / (or a full https:// address).";
  if (v.theme && !(v.theme in bannerThemes)) e.theme = "Choose a background.";
  if (v.startsAt && v.endsAt && v.endsAt.slice(0, 10) < v.startsAt.slice(0, 10)) e.endsAt = "End date must be after the start date.";
  return e;
}

export const handlers: RequestHandler[] = [
  // ---------------- promotions
  route("admin.promotions.list", ({ request }) => {
    requireAdmin(request, "marketing");
    return ok(promoRecords().map((p) => promotionView(p)));
  }),

  route("admin.promotions.save", async ({ request, params }) => {
    const staff = requireAdmin(request, "marketing");
    const b = await body<Partial<PromotionInput>>(request);
    const isNew = params.id === "new";
    const prev = isNew ? undefined : promoRecords().find((p) => p.id === params.id);
    if (!isNew && !prev) return notFound("Promotion", params.id);
    const fields = validatePromotion(b);
    if (Object.keys(fields).length) return invalid(fields);
    const type = b.type!;
    const value = Number(b.value) || 0;
    const buy = Math.max(1, Number(b.buy) || 1);
    const get = Math.max(1, Number(b.get) || 1);
    const rec: AdminPromotionRecord = {
      id: prev?.id ?? uniqueId(b.name!, (x) => promoRecords().some((p) => p.id === x), "promo"),
      name: b.name!.trim(), type, value, min: Number(b.min) || 0, buy, get,
      products: (b.productIds ?? []).map((s) => s.trim()).filter(Boolean), categories: b.category ? [b.category] : [],
      startsAt: b.startsAt ? startOfDay(b.startsAt.slice(0, 10)) : OPEN_START, endsAt: b.endsAt ? endOfDay(b.endsAt.slice(0, 10)) : OPEN_END,
      active: b.active !== false,
      badge: type === "percent" ? `-${value}%` : type === "bxgy" ? `B${buy}F${get}` : undefined,
    };
    if (prev) {
      Object.keys(prev).forEach((k) => delete (prev as unknown as Record<string, unknown>)[k]);
      Object.assign(prev, rec);
    } else promoRecords().unshift(rec);
    persist();
    audit(staff, isNew ? "Promotion created" : "Promotion updated", rec.name);
    return isNew ? created(promotionView(rec)) : ok(promotionView(rec));
  }),

  route("admin.promotions.delete", ({ request, params }) => {
    const staff = requireAdmin(request, "marketing");
    const i = promoRecords().findIndex((p) => p.id === params.id);
    if (i < 0) return notFound("Promotion", params.id);
    const [p] = promoRecords().splice(i, 1);
    persist();
    audit(staff, "Promotion deleted", p.name);
    return noContent();
  }),

  // ---------------- coupons
  route("admin.coupons.list", ({ request }) => {
    requireAdmin(request, "marketing");
    const list = coupons().map((c) => couponView(c));
    return ok(list.sort((a, b) => Number(b.custom) - Number(a.custom) || a.code.localeCompare(b.code)));
  }),

  route("admin.coupons.save", async ({ request, params }) => {
    const staff = requireAdmin(request, "marketing");
    const code = String(params.code).toUpperCase();
    const b = await body<Partial<CouponInput>>(request);
    const prev = coupons().find((c) => c.code === code);
    if (b.isNew && prev) return conflict("CODE_TAKEN", `${code} already exists.`);
    if (!b.isNew && !prev) return notFound("Coupon", code);
    const fields = validateCoupon(code, b, !prev);
    if (Object.keys(fields).length) return invalid(fields);
    const type = couponType(String(b.type));
    const perCustomer = Number(b.maxUses);
    // keeps what the prototype form doesn't edit (start date, first-order rule, on/off, a total limit)
    const rec: CouponRecord = {
      ...(prev ?? {}),
      code, title: b.title!.trim(), label: b.label!.trim(), type, value: type === "shipping" ? 0 : Number(b.value), min: Number(b.min ?? 0),
      maxUses: prev?.perCustomer != null ? Math.max(prev.maxUses, perCustomer) : prev ? perCustomer : NO_TOTAL_LIMIT, perCustomer,
      expiresAt: b.expiresAt!.slice(0, 10), active: prev?.active ?? true, usage: prev?.usage ?? {},
    };
    if (prev) Object.assign(prev, rec);
    else coupons().push(rec);
    persist();
    audit(staff, prev ? "Coupon updated" : "Coupon created", code);
    return prev ? ok(couponView(rec)) : created(couponView(rec));
  }),

  route("admin.coupons.delete", ({ request, params }) => {
    const staff = requireAdmin(request, "marketing");
    const code = String(params.code).toUpperCase();
    const i = coupons().findIndex((c) => c.code === code);
    if (i < 0) return notFound("Coupon", code);
    if (SEED_COUPONS.has(code)) return conflict("BUILT_IN", "Built-in demo coupons cannot be deleted.");
    coupons().splice(i, 1);
    persist();
    audit(staff, "Coupon deleted", code);
    return noContent();
  }),

  // ---------------- banners
  route("admin.banners.list", ({ request }) => {
    requireAdmin(request, "marketing");
    return ok(sortedBanners());
  }),

  // before admin.banners.save: PUT /admin/banners/order would otherwise match /admin/banners/:id
  route("admin.banners.reorder", async ({ request }) => {
    const staff = requireAdmin(request, "marketing");
    const order = (await body<{ order?: string[] }>(request)).order;
    if (!Array.isArray(order)) return invalid({ order: "Send the banner ids in order." });
    const unknown = order.filter((id) => !banners().some((b) => b.id === id));
    if (unknown.length) return invalid({ order: `Unknown banner: ${unknown.join(", ")}.` });
    const next = renumber(applyOrder(sortedBanners(), order));
    banners().splice(0, banners().length, ...next);
    persist();
    audit(staff, "Banners reordered", next.map((b) => b.id).join(", "));
    return ok({ order: next.map((b) => b.id) });
  }),
  route("admin.banners.save", async ({ request, params }) => {
    const staff = requireAdmin(request, "marketing");
    const b = await body<Partial<BannerInput>>(request);
    const isNew = params.id === "new";
    const prev = isNew ? undefined : banners().find((x) => x.id === params.id);
    if (!isNew && !prev) return notFound("Banner", params.id);
    const fields = validateBanner(b);
    if (Object.keys(fields).length) return invalid(fields);
    const rec: Banner = {
      id: prev?.id ?? uniqueId(b.title!, (x) => banners().some((y) => y.id === x), "banner"),
      title: b.title!.trim(), text: b.text?.trim() ?? "", cta: b.cta?.trim() ?? "", href: b.href?.trim() ?? "", theme: b.theme || "teal",
      image: b.image || null, active: b.active !== false, startsAt: b.startsAt ?? "", endsAt: b.endsAt ?? "",
      sort: prev?.sort ?? Math.max(0, ...banners().map((x) => x.sort ?? 0)) + 1,
    };
    if (prev) Object.assign(prev, rec);
    else banners().push(rec);
    persist();
    audit(staff, isNew ? "Banner created" : "Banner updated", rec.title);
    return isNew ? created(rec) : ok(rec);
  }),

  route("admin.banners.delete", ({ request, params }) => {
    const staff = requireAdmin(request, "marketing");
    const i = banners().findIndex((x) => x.id === params.id);
    if (i < 0) return notFound("Banner", params.id);
    const [b] = banners().splice(i, 1);
    const next = renumber(sortedBanners());
    banners().splice(0, banners().length, ...next);
    persist();
    audit(staff, "Banner deleted", b.title);
    return noContent();
  }),

];
