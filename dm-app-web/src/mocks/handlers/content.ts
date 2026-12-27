/* Mock handlers: Storefront content: catalog.banners, content.faq, content.page, contact.send. */
import { HttpResponse, type RequestHandler } from "msw";
import { defineSlice, nextId, nowIso, persist } from "../db";
import { body, currentUser, invalid, lang, notFound, ok, query, route } from "../http";
import { banners } from "../shared-commerce";

export interface FaqItem {
  q: string;
  a: string;
}
export interface CmsPage {
  slug: string;
  title: string;
  body: string;
  updatedAt: string;
}

/** Help centre questions (admin edits them in admin-content.ts via admin.faq.save). */
export const faq = defineSlice<FaqItem[]>("faq", () => [
  { q: "When will my order arrive?", a: "Normal delivery arrives the next day between 9 am and 6 pm. Express arrives within 4 hours if you order before 4 pm. Scheduled and Special Delivery let you pick a date and time." },
  { q: "Why is my final price different?", a: "Fresh fish, meat and produce are weighed when we pack them. You only pay for the actual weight: we hold up to 10% extra on your payment and release or refund any difference." },
  { q: "What if an item is out of stock?", a: "We follow your substitution choice for each item: replace with a similar item (never more expensive), call you first, or refund." },
  { q: "Something wasn't right with my order", a: "Report it from My Orders within 3 days of delivery with a photo. Most issues are refunded to your DailyMarket wallet the same day." },
  { q: "How do points work?", a: "Earn 1 point for every RM1 you pay. Points are added when your order is delivered. 100 points = RM1 off; use from 500 points." },
  { q: "How do I pay?", a: "Pay securely through iPay88 with FPX online banking, Visa / Mastercard, Touch 'n Go eWallet, GrabPay, ShopeePay or Boost. Cash on delivery is available for orders up to RM300." },
  { q: "Can you clean and cut my fish?", a: "Yes. Pick a cutting type on the product page (whole, fillet, cutlet, slice and more). Cleaning and scaling are always free." },
]);

const SEED_AT = "2026-11-01T09:00:00+08:00";
const page = (slug: string, title: string, text: string): CmsPage => ({ slug, title, body: text, updatedAt: SEED_AT });

/** Policy and company pages at /pages/:slug (admin edits them via admin.content.save). */
export const cmsPages = defineSlice<Record<string, CmsPage>>("cmsPages", () => ({
  about: page("about", "About DailyMarket", "DailyMarket brings the wet market to your door. We buy fresh seafood, chicken, meat, vegetables and fruit every morning and cut, clean and pack them to order at our stores in Mont Kiara and Ara Damansara.\n\nEvery order is packed with ice packs in insulated boxes and delivered across Kuala Lumpur and the Klang Valley by our own fleet.\n\nQuestions? WhatsApp us on +60 12-345 6789 or use the contact form."),
  careers: page("careers", "Careers", "We're growing and looking for people who love fresh food.\n\nOpen roles: fishmonger (Mont Kiara), packer (Ara Damansara), delivery driver (Klang Valley, own licence D/E), customer care (Bahasa Malaysia, English and Mandarin).\n\nSend your CV to careers@dailymarket.com.my with the role in the subject line."),
  privacy: page("privacy", "Privacy policy (PDPA)", "DailyMarket Sdn Bhd respects your privacy under the Personal Data Protection Act 2010.\n\nWe collect your name, contact details, delivery addresses and order history to deliver your orders, provide support and, if you agree, send offers.\n\nYou can view, correct or delete your data anytime in My Account, or e-mail privacy@dailymarket.com.my."),
  terms: page("terms", "Terms of use", "By using DailyMarket you agree to these terms.\n\nPrices for items sold by weight are estimates; you pay for the actual weight packed.\n\nPromo codes, points and wallet credit have no cash value and cannot be transferred."),
  returns: page("returns", "Returns & refunds", "Fresh food can't be returned, but if something isn't right we'll make it right.\n\nReport problems within 3 days of delivery from My Orders with a photo. Approved refunds go to your DailyMarket wallet (instant) or your original payment method (3–7 working days)."),
  delivery: page("delivery", "Delivery policy", "We deliver across Kuala Lumpur and the Klang Valley. Fees depend on your zone and delivery option, shown at checkout.\n\nChilled and frozen items travel in insulated boxes with ice packs."),
}));

const PAGE_ALIASES: Record<string, string> = { refunds: "returns", "returns-refunds": "returns" };

export interface ContactMessage {
  ticketId: string;
  name: string;
  email: string;
  phone?: string;
  orderId?: string;
  message: string;
  customerId?: string | null;
  at: string;
}
export const contactMessages = defineSlice<ContactMessage[]>("contactMessages", () => []);

const isEmail = (s: string) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s);

/** Active banners inside their dates, in admin order. */
export function liveBanners(now = Date.now()) {
  return banners()
    .filter((b) => b.active && (!b.startsAt || new Date(b.startsAt).getTime() <= now) && (!b.endsAt || new Date(b.endsAt).getTime() >= now))
    .sort((a, b) => (a.sort ?? 0) - (b.sort ?? 0));
}

export const handlers: RequestHandler[] = [
  route("catalog.banners", () => ok(liveBanners())),

  // Shoppers get the admin-entered zh/ms text (records carry optional i18n), falling back to English.
  // ?all=1 (admin editor) returns the raw records.
  route("content.faq", ({ request }) => {
    if (query(request).get("all")) return ok(faq());
    const l = lang(request);
    return ok(faq().map((f) => {
      const tr = l === "en" ? undefined : (f as FaqItem & { i18n?: Record<string, { q?: string; a?: string }> }).i18n?.[l];
      return { ...f, q: tr?.q || f.q, a: tr?.a || f.a };
    }));
  }),

  route("content.page", ({ params, request }) => {
    const slug = String(params.slug);
    const p = cmsPages()[slug] ?? cmsPages()[PAGE_ALIASES[slug] ?? ""];
    if (!p) return notFound("Page", slug);
    const l = lang(request);
    const tr = query(request).get("all") || l === "en" ? undefined : (p as CmsPage & { i18n?: Record<string, { title?: string; body?: string }> }).i18n?.[l];
    return ok(tr ? { ...p, title: tr.title || p.title, body: tr.body || p.body } : p);
  }),

  route("contact.send", async ({ request }) => {
    const b = await body<Partial<ContactMessage>>(request);
    const name = String(b.name ?? "").trim();
    const email = String(b.email ?? "").trim();
    const message = String(b.message ?? "").trim();
    const fields: Record<string, string> = {};
    if (!name) fields.name = "Enter your name";
    if (!isEmail(email)) fields.email = "Enter a valid email address";
    if (message.length < 10) fields.message = "Write at least 10 characters.";
    if (Object.keys(fields).length) return invalid(fields);
    const d = new Date();
    const ymd = `${d.getFullYear()}${String(d.getMonth() + 1).padStart(2, "0")}${String(d.getDate()).padStart(2, "0")}`;
    const ticketId = `CS-${ymd}-${String(nextId("contact")).padStart(4, "0")}`;
    contactMessages().push({
      ticketId, name, email, message,
      phone: b.phone ? String(b.phone) : undefined,
      orderId: b.orderId ? String(b.orderId) : undefined,
      customerId: currentUser(request)?.id ?? null,
      at: nowIso(),
    });
    persist();
    return HttpResponse.json({ data: { ticketId } } as never, { status: 202 });
  }),
];
