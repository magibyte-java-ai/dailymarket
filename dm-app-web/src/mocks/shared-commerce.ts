/*
 * More slices shared across mock domains: carts, addresses, loyalty ledgers, coupons, promotions, banners and
 * delivery settings. Owners (who writes the logic) are noted; anyone may read.
 */
import type { Address, Banner, Substitution } from "@/api/types";
import commerceSeed from "./seed/commerce.json";
import deliverySeed from "./seed/delivery.json";
import { defineSlice } from "./db";

// ---- carts (owner: handlers/cart.ts) ----
export interface CartLineRecord {
  key: string; // productId|variantId|cut|addons
  productId: string;
  variantId: string;
  cut: string | null;
  addons: string[];
  qty: number;
  selected: boolean;
  substitution: Substitution;
}
export interface CartRecord {
  id: string; // g-<uuid> for guests, c-<customerId> for customers
  lines: CartLineRecord[];
  coupon: string | null;
  substitutionDefault: Substitution;
  usePoints: boolean;
  useWallet: boolean;
  updatedAt: string;
}
export const carts = defineSlice<CartRecord[]>("carts", () => []);

// ---- addresses (owner: handlers/account.ts) ----
export const addresses = defineSlice<Record<string, Address[]>>("addresses", () => ({
  usr_1001: [
    { id: "home", label: "My Home", fullName: "John Daily", phone: "0102486720", line1: "D10, Daily Residences", line2: "Jalan Sri Daily 1", city: "Kuala Lumpur", state: "Kuala Lumpur", postcode: "50480", preferred: true, zone: { id: "A", name: "KL City Centre" } },
    { id: "office", label: "Office", fullName: "John Daily", phone: "0102486720", line1: "Level 12, Menara Daily", line2: "Jalan Ampang", city: "Kuala Lumpur", state: "Kuala Lumpur", postcode: "50450", preferred: false, zone: { id: "A", name: "KL City Centre" } },
  ],
}));

// ---- loyalty ledgers (owner: handlers/loyalty.ts; checkout and admin write entries) ----
export interface LedgerEntry {
  id: string;
  at: string;
  amount: number; // wallet: RM (signed); points: points (signed)
  reason: string;
  ref?: string; // order number, claim number…
  status?: "pending" | "available"; // points only
}
export const wallets = defineSlice<Record<string, { frozen: boolean; entries: LedgerEntry[] }>>("wallets", () => ({
  usr_1001: { frozen: false, entries: [
    { id: "w1", at: "2026-10-02T10:00:00+08:00", amount: 20, reason: "Referral reward: Nur Aina joined", ref: "REF-1" },
    { id: "w2", at: "2026-11-02T12:00:00+08:00", amount: 15, reason: "Refund for DM-888804", ref: "DM-888804" },
    { id: "w3", at: "2026-11-10T12:00:00+08:00", amount: -5, reason: "Used on DM-888801", ref: "DM-888801" },
  ] },
}));
export const points = defineSlice<Record<string, LedgerEntry[]>>("points", () => ({
  usr_1001: [
    { id: "p1", at: "2026-09-12T10:00:00+08:00", amount: 1200, reason: "Earned on orders", status: "available" },
    { id: "p2", at: "2026-11-16T10:00:00+08:00", amount: 114, reason: "Earned on DM-888801", ref: "DM-888801", status: "available" },
    { id: "p3", at: "2026-11-27T10:00:00+08:00", amount: 64, reason: "Pending from DM-888802", ref: "DM-888802", status: "pending" },
  ],
}));
/** RM per point and redemption rules (loyalty_settings). */
export const loyaltySettings = defineSlice("loyaltySettings", () => ({ pointValue: 0.01, minPointsToRedeem: 500, maxRedeemRatio: 0.5, pointsPerRinggit: 1, referralReward: 10, referralMinSpend: 60 }));

export const walletBalance = (customerId: string) =>
  Math.round((wallets()[customerId]?.entries ?? []).reduce((s, e) => s + e.amount, 0) * 100) / 100;
export const pointsBalance = (customerId: string) =>
  (points()[customerId] ?? []).filter((e) => e.status !== "pending").reduce((s, e) => s + e.amount, 0);

// ---- coupons & promotions (owner: handlers/promotions.ts) ----
export interface CouponRecord {
  code: string;
  title: string;
  label: string;
  type: "percent" | "fixed" | "shipping";
  value: number;
  min: number;
  maxUses: number;
  perCustomer?: number;
  expiresAt: string;
  startsAt?: string;
  active: boolean;
  firstOrderOnly?: boolean;
  /** uses so far, per customer id ("guest" for guests) */
  usage: Record<string, number>;
}
export const coupons = defineSlice<CouponRecord[]>("coupons", () =>
  Object.entries(commerceSeed.coupons as Record<string, Omit<CouponRecord, "code" | "usage" | "active">>).map(([code, c]) => ({
    code, active: true, ...c, type: (c.type ?? "percent") as CouponRecord["type"],
    usage: { usr_1001: (commerceSeed.demoCouponUsage as Record<string, number>)[code] ?? 0 },
  })),
);

export interface PromotionRecord {
  id: string;
  name: string;
  type: "percent" | "fixed" | "bogo" | "bxgy" | "threshold";
  value: number;
  /** product slugs; empty with categories set = whole categories */
  products: string[];
  categories: string[];
  startsAt: string;
  endsAt: string;
  active: boolean;
  badge?: string;
  /** bxgy: buy N get M free; threshold: minimum basket */
  buy?: number;
  get?: number;
  min?: number;
}
/** The prototype's three automatic promotions (prototype/js/commerce-ext.js): flash sale ends 3 days after first load. */
export const promotions = defineSlice<PromotionRecord[]>("promotions", () => {
  const day = (offset: number) => {
    const d = new Date();
    d.setDate(d.getDate() + offset);
    return d.toISOString().slice(0, 10);
  };
  return [
    { id: "flash-shellfish", name: "Flash sale: 15% off shellfish", type: "percent", value: 15, products: [], categories: ["shellfish"], startsAt: `${day(0)}T00:00:00+08:00`, endsAt: `${day(3)}T23:59:59+08:00`, active: true, badge: "-15% Flash" },
    { id: "bogo-kembung", name: "Buy 2 Kembung, get 1 free", type: "bxgy", value: 0, buy: 2, get: 1, products: ["kembung"], categories: [], startsAt: "2026-01-01T00:00:00+08:00", endsAt: "2099-12-31T23:59:59+08:00", active: true, badge: "Buy 2 get 1" },
    { id: "spend-150", name: "Spend RM150, save RM10", type: "threshold", value: 10, min: 150, products: [], categories: [], startsAt: "2026-01-01T00:00:00+08:00", endsAt: "2099-12-31T23:59:59+08:00", active: false },
  ];
});

/** SST: 0% on fresh food (exempt), 5% on taxable items like ready-to-cook and dry products. */
export const TAXABLE_CATEGORIES = ["ready", "dry", "frozen"];
export const SST_RATE = 0.05;

// ---- content (owner: handlers/content.ts; admin edits in admin-content.ts) ----
export const banners = defineSlice<Banner[]>("banners", () =>
  (commerceSeed.banners as unknown as Banner[]).map((b, i) => ({ ...b, sort: i + 1, href: (b.href ?? "").replace(/^#/, "") })),
);
export const bannerThemes = commerceSeed.bannerThemes as Record<string, { label: string; cls: string; text: string }>;

// ---- delivery (owner: handlers/delivery.ts; admin edits in admin-delivery.ts) ----
export interface Zone {
  id: string;
  name: string;
  areas: string;
  ranges: [number, number][];
  days: number[]; // 0 = Sunday
  fees: Record<string, number | null>;
  freeOver: number | null;
  leadDays: number;
}
export interface DeliveryConfig {
  /** enabled: false hides the option at checkout (Admin › Delivery); group is "collect" for pickup in the seed */
  shipping: { id: string; group: "delivery" | "pickup" | "collect"; icon?: string; label: string; detail?: string; fee: number; freeOver: number | null; enabled?: boolean }[];
  zones: Zone[];
  windowDays: number;
  orderCutoffHour: number;
  expressCutoffHour: number;
  holidays: Record<string, string>;
  closures: Record<string, string>;
  scheduledWindows: string[];
  special: { daysAhead: number; slots: string[]; handling: { id: string; label: string }[] };
  pickupStores: { id: string; name: string; address: string; hours?: string }[];
  pickupSlots: string[];
  /** booked count per "zone|date|slot", simulated capacity */
  booked: Record<string, number>;
  slotCapacity: number;
}
export const deliveryConfig = defineSlice<DeliveryConfig>("deliveryConfig", () => {
  const d = deliverySeed as unknown as {
    shipping: DeliveryConfig["shipping"]; zones: Zone[]; config: Omit<DeliveryConfig, "shipping" | "zones" | "special" | "pickupStores" | "pickupSlots" | "booked" | "slotCapacity">;
    specialDelivery: DeliveryConfig["special"]; pickupStores: DeliveryConfig["pickupStores"]; pickupSlots: string[];
  };
  return { shipping: d.shipping, zones: d.zones, ...d.config, special: d.specialDelivery, pickupStores: d.pickupStores, pickupSlots: d.pickupSlots, booked: {}, slotCapacity: 20 };
});
export const locations = () => (deliverySeed as unknown as { locations: { name: string; area?: string; postcode: string; popular?: boolean }[] }).locations;
export const malaysianStates = () => (deliverySeed as unknown as { states: string[] }).states;

export function zoneForPostcode(postcode: string): Zone | null {
  const n = Number(postcode);
  if (!/^\d{5}$/.test(postcode)) return null;
  return deliveryConfig().zones.find((z) => z.ranges.some(([a, b]) => n >= a && n <= b)) ?? null;
}
