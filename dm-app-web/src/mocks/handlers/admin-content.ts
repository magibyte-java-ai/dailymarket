/* Mock handlers: admin.content.save, admin.faq.save, admin.reviews.*, admin.delivery.*.
 *
 * Pages and FAQ live in area A's slices (handlers/content.ts: cmsPages, faq). Admin adds optional `i18n`
 * (zh/ms) and `versions` (last 10 saves) to those records; pageView / faqView give the translated shopper view. */
import type { RequestHandler } from "msw";
import type { Lang } from "@/api/types";
import { findOverlaps, overlapMessage } from "@/features/admin-catalog/lib/zones";
import type { AdminReview, ContentPage, DeliverySettings, FaqItem as AdminFaqItem, ReviewsMeta } from "@/features/admin-catalog/types";
import { nowIso, persist } from "../db";
import { body, invalid, noContent, notFound, ok, paged, query, requireAdmin, route } from "../http";
import { productName, products, reviews, type ReviewRecord } from "../shared";
import { deliveryConfig } from "../shared-commerce";
import { audit } from "./admin-catalog";
import { cmsPages, faq, type CmsPage, type FaqItem } from "./content";

// ---------------------------------------------------------------- CMS (slices owned by area A in handlers/content.ts)
type PageRecord = CmsPage & Pick<ContentPage, "i18n" | "versions">;
type FaqRecord = FaqItem & Pick<AdminFaqItem, "i18n">;
const PAGE_ALIASES: Record<string, string> = { refunds: "returns", "returns-refunds": "returns" };
const pageRecords = () => cmsPages() as Record<string, PageRecord>;
const faqRecords = () => faq() as FaqRecord[];

/** A page as the shopper sees it, in their language (English when there is no translation). For handlers/content.ts. */
export function pageView(p: PageRecord, l: Lang) {
  const tr = l === "en" ? undefined : p.i18n?.[l];
  return { slug: p.slug, title: tr?.title || p.title, body: tr?.body || p.body, updatedAt: p.updatedAt };
}
/** The FAQ in the shopper's language. For handlers/content.ts. */
export function faqView(l: Lang) {
  return faqRecords().map((f) => {
    const tr = l === "en" ? undefined : f.i18n?.[l];
    return { q: tr?.q || f.q, a: tr?.a || f.a };
  });
}
// ---------------------------------------------------------------- reviews
const reviewStatus = (r: ReviewRecord) => r.status ?? "published";
const REVIEW_FILTERS: Record<string, (r: ReviewRecord) => boolean> = {
  unreplied: (r) => r.rating <= 3 && !r.reply && reviewStatus(r) === "published",
  low: (r) => r.rating <= 2,
  photos: (r) => (r.photos ?? []).length > 0,
  hidden: (r) => reviewStatus(r) === "hidden",
  pending: (r) => reviewStatus(r) === "pending",
};

function reviewView(r: ReviewRecord): AdminReview {
  const p = products().find((x) => x.id === r.productId);
  const { customerId: _c, votes: _v, ...rest } = r;
  void _c;
  void _v;
  return { ...rest, status: reviewStatus(r), productName: p ? productName(p, "en") : r.productId, productImage: p?.images?.[0] ?? null };
}

// ---------------------------------------------------------------- delivery
function deliverySettings(): DeliverySettings {
  const { booked: _b, ...rest } = deliveryConfig();
  void _b;
  return structuredClone(rest) as DeliverySettings;
}

const DATE = /^\d{4}-\d{2}-\d{2}$/;

export function validateDelivery(s: DeliverySettings): Record<string, string> {
  const e: Record<string, string> = {};
  s.shipping.forEach((m, i) => {
    if (!m.label?.trim()) e[`shipping.${i}.label`] = "Every option needs a name.";
    if (!(Number(m.fee) >= 0)) e[`shipping.${i}.fee`] = `${m.label}: base fee must be 0 or more.`;
    if (m.freeOver != null && !(Number(m.freeOver) >= 0)) e[`shipping.${i}.freeOver`] = `${m.label}: free-over amount must be 0 or more.`;
  });
  if (!s.shipping.some((m) => m.enabled !== false && m.group === "delivery")) e.shipping = "Keep at least one delivery option on.";
  const ids = new Set<string>();
  s.zones.forEach((z, i) => {
    if (!z.id?.trim()) e[`zones.${i}.id`] = "Zone code is required.";
    else if (ids.has(z.id)) e[`zones.${i}.id`] = `Zone ${z.id} is listed twice.`;
    ids.add(z.id);
    if (!z.name?.trim()) e[`zones.${i}.name`] = "Zone name is required.";
    if (!z.ranges?.length) e[`zones.${i}.ranges`] = "Add at least one postcode range.";
    else if (z.ranges.some(([a, b]) => !(Number.isInteger(a) && Number.isInteger(b) && a >= 1000 && b <= 99999 && a <= b))) e[`zones.${i}.ranges`] = "Postcode ranges must be 5-digit, start ≤ end.";
    if (!z.days?.length) e[`zones.${i}.days`] = `Zone ${z.id}: pick at least one delivery day.`;
    if (!(Number.isInteger(z.leadDays) && z.leadDays >= 0 && z.leadDays <= 7)) e[`zones.${i}.leadDays`] = `Zone ${z.id}: days' notice must be 0–7.`;
    if (z.freeOver != null && !(z.freeOver >= 0)) e[`zones.${i}.freeOver`] = `Zone ${z.id}: free delivery amount must be 0 or more.`;
    for (const [k, v] of Object.entries(z.fees ?? {})) if (v != null && !(v >= 0)) e[`zones.${i}.fees.${k}`] = `Zone ${z.id}: prices must be 0 or more.`;
  });
  const overlaps = findOverlaps(s.zones);
  if (overlaps.length) e.zones = overlapMessage(overlaps[0]);
  if (!(Number.isInteger(s.windowDays) && s.windowDays >= 7 && s.windowDays <= 90)) e.windowDays = "Book up to must be 7–90 days.";
  for (const k of ["orderCutoffHour", "expressCutoffHour"] as const) if (!(Number.isInteger(s[k]) && s[k] >= 0 && s[k] <= 23)) e[k] = "Choose an hour.";
  for (const k of ["holidays", "closures"] as const) for (const [d, r] of Object.entries(s[k] ?? {})) {
    if (!DATE.test(d)) e[k] = `“${d}” isn't a date.`;
    else if (!String(r).trim()) e[k] = `${d}: enter the reason shoppers will see.`;
  }
  const dupes = (list: string[]) => list.some((x, i) => !x.trim() || list.findIndex((y) => y.toLowerCase() === x.toLowerCase()) !== i);
  if (dupes(s.scheduledWindows)) e.scheduledWindows = "Windows must be unique and not empty.";
  if (dupes(s.special.slots)) e["special.slots"] = "Slots must be unique and not empty.";
  if (dupes(s.pickupSlots)) e.pickupSlots = "Pick-up times must be unique and not empty.";
  if (dupes(s.special.handling.map((h) => h.label))) e["special.handling"] = "Handling requests must be unique and not empty.";
  s.pickupStores.forEach((st, i) => {
    if (!st.name?.trim() || !st.address?.trim()) e[`pickupStores.${i}`] = "Store name and address are required.";
  });
  if (!(Number.isInteger(s.slotCapacity) && s.slotCapacity >= 1 && s.slotCapacity <= 500)) e.slotCapacity = "Orders per slot must be 1–500.";
  if (!(Number.isInteger(s.special.daysAhead) && s.special.daysAhead >= 1 && s.special.daysAhead <= 60)) e["special.daysAhead"] = "Special Delivery days ahead must be 1–60.";
  return e;
}

export const handlers: RequestHandler[] = [
  // ---------------- pages & FAQ
  route("admin.content.save", async ({ request, params }) => {
    const staff = requireAdmin(request, "settings");
    const raw = String(params.slug).toLowerCase();
    if (!/^[a-z0-9-]{2,40}$/.test(raw)) return invalid({ slug: "Use 2–40 lowercase letters, numbers or dashes." });
    const slug = pageRecords()[raw] ? raw : (PAGE_ALIASES[raw] ?? raw);
    const b = await body<Pick<ContentPage, "title" | "body" | "i18n">>(request);
    const fields: Record<string, string> = {};
    if (!b.title?.trim()) fields.title = "Title is required.";
    if (!b.body?.trim()) fields.body = "Text is required.";
    if (Object.keys(fields).length) return invalid(fields);
    let page = pageRecords()[slug];
    if (!page) {
      page = { slug, title: "", body: "", updatedAt: nowIso(), i18n: {}, versions: [] };
      pageRecords()[slug] = page;
    } else {
      page.versions = [{ at: page.updatedAt ?? nowIso(), by: "", title: page.title, body: page.body, i18n: page.i18n }, ...(page.versions ?? [])].slice(0, 10);
    }
    Object.assign(page, { title: b.title.trim(), body: b.body.replace(/\r\n/g, "\n").trim(), i18n: b.i18n ?? {}, updatedAt: nowIso() });
    if (page.versions?.[0] && !page.versions[0].by) page.versions[0].by = staff.name;
    persist();
    audit(staff, "Page saved", `${page.title} (/pages/${slug})`);
    return ok(page);
  }),

  route("admin.faq.save", async ({ request }) => {
    const staff = requireAdmin(request, "settings");
    const items = (await body<{ items?: FaqRecord[] }>(request)).items;
    if (!Array.isArray(items)) return invalid({ items: "Send the FAQ items." });
    // Prototype saveFaq: rows without a question are dropped; an answer may be empty.
    const next = items.filter((f) => f.q?.trim()).map((f) => ({ q: f.q.trim(), a: (f.a ?? "").trim(), i18n: f.i18n ?? {} }));
    faq().splice(0, faq().length, ...next);
    persist();
    audit(staff, "FAQ saved", `${next.length} questions`);
    return ok({ count: next.length, updatedAt: nowIso(), items: next });
  }),

  // ---------------- reviews
  route("admin.reviews.list", ({ request }) => {
    requireAdmin(request, "customers");
    const q = query(request);
    const all = reviews();
    let list = all.filter(REVIEW_FILTERS[q.get("show") ?? ""] ?? (() => true));
    const rating = Number(q.get("rating"));
    if (rating >= 1 && rating <= 5) list = list.filter((r) => r.rating === rating);
    const productId = q.get("productId");
    if (productId) list = list.filter((r) => r.productId === productId);
    const text = (q.get("q") ?? "").trim().toLowerCase();
    if (text) list = list.filter((r) => `${r.title ?? ""} ${r.text} ${r.author} ${r.productId}`.toLowerCase().includes(text));
    const [field, dir] = (q.get("sort") ?? "date,desc").split(",");
    const m = dir === "asc" ? 1 : -1;
    list = [...list].sort((a, b) => (field === "rating" ? a.rating - b.rating : a.date.localeCompare(b.date)) * m);
    const published = all.filter((r) => reviewStatus(r) === "published");
    const counts: ReviewsMeta["counts"] = {
      all: all.length, published: published.length,
      average: published.length ? Math.round((published.reduce((s, r) => s + r.rating, 0) / published.length) * 100) / 100 : 0,
      unreplied: all.filter(REVIEW_FILTERS.unreplied).length, low: all.filter(REVIEW_FILTERS.low).length,
      photos: all.filter(REVIEW_FILTERS.photos).length, hidden: all.filter(REVIEW_FILTERS.hidden).length,
    };
    return paged(request, list.map(reviewView), { counts });
  }),

  route("admin.reviews.update", async ({ request, params }) => {
    const staff = requireAdmin(request, "customers");
    const r = reviews().find((x) => x.id === params.id);
    if (!r) return notFound("Review", params.id);
    const { status } = await body<{ status?: string }>(request);
    if (status !== "published" && status !== "hidden") return invalid({ status: "Status must be published or hidden." });
    r.status = status;
    persist();
    audit(staff, status === "hidden" ? "Review hidden" : "Review published", `${r.author} on ${r.productId}`);
    return ok(reviewView(r));
  }),

  route("admin.reviews.reply", async ({ request, params }) => {
    const staff = requireAdmin(request, "customers");
    const r = reviews().find((x) => x.id === params.id);
    if (!r) return notFound("Review", params.id);
    const text = String((await body<{ text?: string }>(request)).text ?? "").trim();
    if (text.length > 600) return invalid({ text: "Up to 600 characters." });
    r.reply = text ? { text, at: nowIso(), by: "DailyMarket" } : null;
    persist();
    audit(staff, text ? "Review reply saved" : "Review reply removed", `${r.author} on ${r.productId}`);
    return ok(reviewView(r));
  }),

  route("admin.reviews.delete", ({ request, params }) => {
    const staff = requireAdmin(request, "customers");
    const i = reviews().findIndex((x) => x.id === params.id);
    if (i < 0) return notFound("Review", params.id);
    const [r] = reviews().splice(i, 1);
    persist();
    audit(staff, "Review deleted", `${r.author} on ${r.productId}`);
    return noContent();
  }),

  route("admin.reviews.deleteComment", ({ request, params }) => {
    const staff = requireAdmin(request, "customers");
    const r = reviews().find((x) => x.id === params.id);
    if (!r) return notFound("Review", params.id);
    const before = r.comments.length;
    r.comments = r.comments.filter((c) => c.id !== params.commentId);
    if (r.comments.length === before) return notFound("Comment", params.commentId);
    persist();
    audit(staff, "Review comment removed", `on ${r.author}'s review of ${r.productId}`);
    return noContent();
  }),

  // ---------------- delivery settings
  route("admin.delivery.get", ({ request }) => {
    requireAdmin(request, "settings");
    return ok(deliverySettings());
  }),

  route("admin.delivery.save", async ({ request }) => {
    const staff = requireAdmin(request, "settings");
    const s = await body<DeliverySettings>(request);
    if (!Array.isArray(s.shipping) || !Array.isArray(s.zones) || !s.special) return invalid({ settings: "Send the full delivery settings." });
    const fields = validateDelivery(s);
    if (Object.keys(fields).length) return invalid(fields);
    const cfg = deliveryConfig();
    Object.assign(cfg, {
      shipping: s.shipping.map((m) => ({ ...m, fee: Math.round(Number(m.fee) * 100) / 100 })), zones: s.zones, windowDays: s.windowDays,
      orderCutoffHour: s.orderCutoffHour, expressCutoffHour: s.expressCutoffHour, holidays: s.holidays, closures: s.closures,
      scheduledWindows: s.scheduledWindows, special: s.special, pickupStores: s.pickupStores, pickupSlots: s.pickupSlots, slotCapacity: s.slotCapacity,
    });
    persist();
    audit(staff, "Delivery settings saved", `${s.zones.length} zones, ${s.shipping.filter((m) => m.enabled !== false).length} options on`);
    return ok(deliverySettings());
  }),
];
