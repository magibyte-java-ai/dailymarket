/*
 * Slices shared by several mock domains (catalogue, users, sessions, orders, carts) and the helpers that
 * turn prototype seed records into the API's response shapes. Domain-only slices live in handlers/<domain>.ts.
 */
import type { Category, Lang, Order, Product, ProductSummary, Review, Session, User, Variant } from "@/api/types";
import catalogSeed from "./seed/catalog.json";
import reviewsSeed from "./seed/reviews.json";
import i18nSeed from "./seed/i18n.json";
import { defineSlice, nowIso } from "./db";

// ---------------------------------------------------------------- catalogue
export interface SeedVariant {
  id: string;
  label: string;
  price: number;
  stock?: number;
  grams?: number;
  /** admin-managed: was-price for this size, and whether the size is on sale (false = hidden from the shop) */
  compareAt?: number | null;
  active?: boolean;
}

/** Admin-entered translations; they win over the prototype dictionary (i18n.json). */
export type ProductI18n = Partial<Record<"zh" | "ms", { name?: string; description?: string }>>;

export interface SeedProduct {
  id: string;
  vendorId?: string;
  name: string;
  category: string;
  subcategory?: string;
  emoji?: string;
  tint?: string;
  rating?: number;
  reviewCount?: number;
  compareAt?: number | null;
  description?: string;
  specs?: Record<string, string>;
  variants: SeedVariant[];
  images?: string[];
  cutImages?: Record<string, string>;
  tags?: string[];
  optionGroups?: Product["optionGroups"];
  info?: { nutrition?: string; served?: string; storage?: string };
  pricePerKg?: number;
  isNew?: boolean;
  /** admin-managed translations (Admin › Products) */
  i18n?: ProductI18n;
  /** admin-managed */
  status?: "active" | "draft" | "archived";
  createdAt?: string;
}

export const products = defineSlice<SeedProduct[]>("products", () =>
  (catalogSeed.products as unknown as SeedProduct[]).map((p, i) => ({ ...p, status: "active", createdAt: new Date(Date.UTC(2026, 0, 1 + i)).toISOString() })),
);
export const categories = defineSlice<Category[]>("categories", () => catalogSeed.categories as unknown as Category[]);
export const optionLibrary = defineSlice<Product["optionGroups"]>("optionLibrary", () => catalogSeed.optionLibrary as unknown as Product["optionGroups"]);

const I18N = i18nSeed.data as unknown as {
  PRODUCTS: Record<"zh" | "ms", Record<string, [string, string]>>;
  TERMS: Record<"zh" | "ms", Record<string, string>>;
  INFO: Record<"zh" | "ms", Record<string, [string, string]>>;
};

/** Translates a catalogue term (subcategory labels, tags, cut names) like DM.L.term in the prototype. */
export function term(text: string, lang: Lang): string {
  return lang === "en" ? text : (I18N.TERMS[lang]?.[text] ?? text);
}

export function productName(p: SeedProduct, lang: Lang): string {
  return lang === "en" ? p.name : (p.i18n?.[lang]?.name || I18N.PRODUCTS[lang]?.[p.id]?.[0] || p.name);
}

/** Sizes on sale (admin can switch a size off without deleting it). */
export const liveVariants = (p: SeedProduct) => {
  const live = p.variants.filter((v) => v.active !== false);
  return live.length ? live : p.variants;
};

export function findProduct(slug: string): SeedProduct | undefined {
  return products().find((p) => p.id === slug);
}

export const isInStock = (p: SeedProduct) => liveVariants(p).some((v) => (v.stock ?? 0) > 0);
export const cheapestVariant = (p: SeedProduct) => liveVariants(p).reduce((a, b) => (b.price < a.price ? b : a), liveVariants(p)[0]);

export function toSummary(p: SeedProduct, lang: Lang): ProductSummary {
  const v = cheapestVariant(p);
  return {
    id: p.id,
    name: productName(p, lang),
    category: p.category,
    subcategory: p.subcategory,
    image: p.images?.[0] ?? null,
    emoji: p.emoji,
    tint: p.tint,
    price: v?.price ?? 0,
    compareAt: p.compareAt ?? null,
    unitLabel: v?.label,
    pricePer100g: v?.grams ? Math.round((v.price / v.grams) * 100 * 100) / 100 : null,
    inStock: isInStock(p),
    isNew: !!p.isNew,
    rating: p.rating,
    reviewCount: p.reviewCount,
    hasOptions: (p.optionGroups?.length ?? 0) > 0,
  };
}

export function toProduct(p: SeedProduct, lang: Lang): Product {
  const tr = lang === "en" ? undefined : I18N.PRODUCTS[lang]?.[p.id];
  const info = lang === "en" ? p.info : I18N.INFO[lang]?.[p.category] ? { nutrition: I18N.INFO[lang][p.category][0], served: I18N.INFO[lang][p.category][1] } : p.info;
  return {
    ...toSummary(p, lang),
    description: (lang !== "en" && p.i18n?.[lang]?.description) || (tr?.[1] ?? p.description),
    images: p.images ?? [],
    cutImages: p.cutImages,
    tags: (p.tags ?? []).map((t) => term(t, lang)),
    specs: p.specs,
    info,
    variants: liveVariants(p).map((v): Variant => ({ id: v.id, label: v.label, grams: v.grams, price: v.price, stock: v.stock ?? 0, compareAt: v.compareAt ?? null })),
    optionGroups: (p.optionGroups ?? []).map((g) => ({ ...g, choices: g.choices.map((c) => ({ ...c })) })),
    vendorId: p.vendorId,
    soldByWeight: p.variants.some((v) => !!v.grams),
  };
}

// ---------------------------------------------------------------- reviews
export type ReviewRecord = Review & { customerId?: string; votes?: string[] };
export const reviews = defineSlice<ReviewRecord[]>("reviews", () =>
  (reviewsSeed.reviews as unknown as ReviewRecord[]).map((r) => ({ ...r, photos: r.photos ?? [], comments: r.comments ?? [], helpful: r.helpful ?? 0 })),
);

// ---------------------------------------------------------------- users & sessions
export interface MockUser extends User {
  kind: "customer" | "staff";
  password?: string;
  status: "active" | "blocked" | "deleted";
  /** staff role code (owner, manager, packer, driver…) */
  roleCode?: string;
}

/**
 * Demo accounts (mock mode only):
 *   customer  dailymart@gmail.com / password123   (or OTP to 0102486720 with code 1234)
 *   owner     admin@dailymarket.com.my / admin123
 *   packer    packer@dailymarket.com.my / packer123
 */
export const users = defineSlice<MockUser[]>("users", () => [
  { id: "usr_1001", kind: "customer", name: "John Daily", email: "dailymart@gmail.com", phone: "0102486720", lang: "en", password: "password123", status: "active", createdAt: "2026-01-12T09:00:00+08:00" },
  { id: "usr_1002", kind: "customer", name: "Nur Aina", email: "nur.aina@example.com", phone: "0123456789", lang: "ms", password: "password123", status: "active", createdAt: "2026-03-02T10:00:00+08:00" },
  { id: "usr_1003", kind: "customer", name: "Ravi Kumar", email: "ravi.kumar@example.com", phone: "0198765432", lang: "en", password: "password123", status: "active", createdAt: "2026-05-18T14:00:00+08:00" },
  { id: "usr_1004", kind: "customer", name: "Mei Ling Tan", email: "meiling.tan@example.com", phone: "0167788990", lang: "zh", password: "password123", status: "active", createdAt: "2026-08-09T09:30:00+08:00" },
  { id: "stf_9001", kind: "staff", name: "Aina Rahman", email: "admin@dailymarket.com.my", phone: "0133334444", lang: "en", password: "admin123", status: "active", roleCode: "owner", role: "Owner", permissions: ["*"] },
  { id: "stf_9002", kind: "staff", name: "Kumar S.", email: "packer@dailymarket.com.my", phone: "0135556666", lang: "en", password: "packer123", status: "active", roleCode: "packer", role: "Packer", permissions: ["orders", "inventory"] },
]);

export interface MockSession {
  token: string;
  refreshToken: string;
  userId: string;
  expiresAt: string;
}
export const sessions = defineSlice<MockSession[]>("sessions", () => []);

/** Issues a session like dm-identity-app-service (access token 15 min in the real backend; 7 days here for convenience). */
export function issueSession(u: MockUser): Session {
  const s: MockSession = {
    token: `mock.${u.id}.${crypto.randomUUID()}`,
    refreshToken: `mockr.${crypto.randomUUID()}`,
    userId: u.id,
    expiresAt: new Date(Date.now() + 7 * 864e5).toISOString(),
  };
  sessions().push(s);
  return {
    user: publicUser(u),
    token: s.token,
    expiresAt: s.expiresAt,
    refreshToken: s.refreshToken,
    refreshExpiresAt: new Date(Date.now() + 30 * 864e5).toISOString(),
    admin: u.kind === "staff",
  };
}

export function publicUser(u: MockUser): User {
  return { id: u.id, name: u.name, email: u.email, phone: u.phone, lang: u.lang, createdAt: u.createdAt, role: u.role, permissions: u.permissions };
}

// ---------------------------------------------------------------- orders
/** Order as stored by the mock: the API's Order view plus owner and internal fields. */
export type OrderRecord = Order & { customerId: string | null; cartId?: string | null; paymentRef?: string | null };

export const orders = defineSlice<OrderRecord[]>("orders", () => seedOrders());

function seedOrders(): OrderRecord[] {
  const pick = (slug: string) => products().find((p) => p.id === slug) ?? products()[0];
  const mk = (n: number, customerId: string, status: Order["status"], daysAgo: number, slugs: string[], pay: Order["payment"]["status"], method: "fpx" | "card" | "ewallet" | "cod"): OrderRecord => {
    const created = new Date(Date.now() - daysAgo * 864e5).toISOString();
    const items = slugs.map((slug, i) => {
      const p = pick(slug);
      const v = p.variants[0];
      const qty = 1 + (i % 2);
      return { productId: p.id, name: p.name, image: p.images?.[0] ?? null, variant: v.label, cut: null, addons: [], qty, unitPrice: v.price, unitExtra: 0, lineTotal: Math.round(v.price * qty * 100) / 100, weighed: !!v.grams, estGrams: v.grams ? v.grams * qty : null };
    });
    const subtotal = Math.round(items.reduce((s, i) => s + i.lineTotal, 0) * 100) / 100;
    const shipping = subtotal >= 168 ? 0 : 12;
    const total = Math.round((subtotal + shipping) * 100) / 100;
    const history: Order["history"] = [{ status: "ordered", at: created, by: "customer" }];
    const flow: Order["status"][] = ["confirmed", "packed", "in_transit", "delivered"];
    const upto = status === "canceled" ? 0 : flow.indexOf(status) + 1;
    flow.slice(0, upto).forEach((s, i) => history.push({ status: s, at: new Date(new Date(created).getTime() + (i + 1) * 3 * 3600e3).toISOString(), by: "staff" }));
    if (status === "canceled") history.push({ status: "canceled", at: new Date(new Date(created).getTime() + 3600e3).toISOString(), by: "customer", note: "Changed my mind" });
    const u = users().find((x) => x.id === customerId)!;
    return {
      id: `DM-8888${String(n).padStart(2, "0")}`,
      customerId,
      status,
      payment: { status: pay, method: { fpx: "iPay88 · Online Banking (FPX)", card: "iPay88 · Credit / Debit Card", ewallet: "iPay88 · Touch 'n Go eWallet", cod: "Cash on delivery" }[method], paidAt: pay === "paid" ? created : null },
      paymentMethod: { type: method, ...(method === "fpx" ? { bank: "Maybank2u" } : method === "ewallet" ? { wallet: "tng" } : method === "card" ? { card: "Visa •••• 4242" } : {}) },
      createdAt: created,
      items,
      totals: { itemCount: items.reduce((s, i) => s + i.qty, 0), subtotal, discount: 0, promotions: [], promoTotal: 0, shipping, shippingSaved: shipping === 0 ? 12 : 0, sst: 0, taxRate: 0, pointsUsed: 0, pointsAmount: 0, walletAmount: 0, total, weightHold: 0, pointsToEarn: Math.floor(total), currency: "MYR" },
      coupon: null,
      fulfilment: { type: "delivery", method: "standard", date: created.slice(0, 10), slot: "9 am – 6 pm", address: { id: "home", label: "My Home", fullName: u.name, phone: u.phone, line1: "D10, Daily Residences", line2: "Jalan Sri Daily 1", city: "Kuala Lumpur", state: "Kuala Lumpur", postcode: "50480", preferred: true, zone: { id: "A", name: "KL City Centre" } }, handling: [], note: "" },
      contact: { fullName: u.name, email: u.email, phone: u.phone },
      tracking: status === "in_transit" || status === "delivered" ? { number: `DMX00${888800 + n}`, carrier: "DailyMarket Fleet", driver: { name: "Ahmad Faizal", phone: "012-338 4471", vehicle: "Van · VKL 4821" } } : null,
      canCancel: status === "ordered" || status === "confirmed",
      pointsToEarn: Math.floor(total),
      pointsCredited: status === "delivered" ? Math.floor(total) : 0,
      einvoice: null,
      adjustments: [],
      refunds: [],
      notes: [],
      history,
      consent: { pdpa: true, marketing: false },
    };
  };
  return [
    mk(1, "usr_1001", "delivered", 12, ["seven-star-grouper", "tiger-prawns"], "paid", "card"),
    mk(2, "usr_1001", "in_transit", 1, ["salmon-fillet", "blue-mussels"], "paid", "fpx"),
    mk(3, "usr_1001", "ordered", 0, ["sea-bass"], "cod_due", "cod"),
    mk(4, "usr_1001", "canceled", 20, ["red-snapper"], "refunded", "ewallet"),
    mk(5, "usr_1002", "confirmed", 0, ["norwegian-salmon-trout", "tiger-prawns"], "paid", "fpx"),
    mk(6, "usr_1003", "packed", 0, ["seven-star-grouper"], "paid", "card"),
    mk(7, "usr_1004", "delivered", 5, ["salmon-fillet"], "paid", "ewallet"),
  ];
}

export const touch = <T extends { updatedAt?: string }>(x: T): T => Object.assign(x, { updatedAt: nowIso() });
