/* Admin catalogue, marketing, content and settings: request/response types not in api/types.ts. */
import type { Banner, OptionGroup, Review } from "@/api/types";

export type ProductStatus = "active" | "draft" | "archived";
export type LangCode = "zh" | "ms";
export type Translations = Partial<Record<LangCode, { name?: string; description?: string }>>;

// ---------------------------------------------------------------- products
/** Where a product comes from (prototype list filter "Source"). */
export type ProductSource = "demo" | "edited" | "added";

/** GET /admin/products row. */
export interface AdminProductRow {
  id: string;
  name: string;
  category: string;
  subcategory?: string;
  image?: string | null;
  emoji?: string;
  price: number;
  priceMax: number;
  compareAt?: number | null;
  variants: number;
  stock: number;
  soldByWeight: boolean;
  status: ProductStatus;
  isNew: boolean;
  hasOptions: boolean;
  hasPhoto: boolean;
  onPromotion: boolean;
  builtIn: boolean;
  source: ProductSource;
  createdAt?: string;
}

export interface AdminVariant {
  id: string;
  label: string;
  grams?: number | null;
  price: number;
  compareAt?: number | null;
  stock: number;
  active?: boolean;
}

/** A weight that was priced directly; the 50 g steps in between are priced smoothly (prototype weightPoints). */
export interface WeightPoint {
  id?: string;
  g: number;
  price: number;
  stock: number;
}

/**
 * A product as the editor writes it (PUT /admin/products/:id body, prototype api-spec).
 * `weighed: true`: `variants` are the price points (e.g. 500 g and 1 kg) and the server expands them into
 * `maxOptions` sizes in 50 g steps. `weighed: false`: `variants` are the fixed sizes / packs.
 */
export interface ProductInput {
  id?: string;
  name: string;
  i18n: Translations;
  description: string;
  category: string;
  subcategory: string;
  emoji?: string;
  tags: string[];
  specs: Record<string, string>;
  info: { nutrition?: string; served?: string; storage?: string };
  images: string[];
  cutImages: Record<string, string>;
  weighed: boolean;
  maxOptions?: number | null;
  variants: AdminVariant[];
  compareAt?: number | null;
  optionGroups: OptionGroup[];
  isNew: boolean;
  status: ProductStatus;
}

/** GET /admin/products?ids=…&detail=true: `variants` are the expanded sizes; `weightPoints` the priced weights. */
export interface AdminProduct extends ProductInput {
  id: string;
  builtIn: boolean;
  source: ProductSource;
  weightPoints?: WeightPoint[];
  createdAt?: string;
  updatedAt?: string;
}

/** POST /admin/products/bulk */
export type BulkAction = { action: "status"; status: ProductStatus; ids: string[] } | { action: "delete"; ids: string[] };
export interface BulkResult {
  ok: string[];
  failed: { id: string; reason: string; message: string }[];
}

/** POST /admin/products/import */
export interface ImportRequest {
  csv: string;
  updateExisting: boolean;
}
export interface ImportResult {
  created: number;
  updated: number;
  failed: { line: number; errors: string[] }[];
}

/** POST /admin/media (multipart) */
export interface MediaUpload {
  id: string;
  url: string;
  width?: number;
  height?: number;
  size: number;
}

// ---------------------------------------------------------------- categories & options
export interface CategoryInput {
  label: string;
  emoji: string;
  /** only when creating */
  subcategories?: string[];
}

// ---------------------------------------------------------------- inventory
export interface InventoryRow {
  productId: string;
  name: string;
  image?: string | null;
  emoji?: string;
  category: string;
  soldByWeight: boolean;
  stock: number;
  lowStock: boolean;
  waiting: number;
  variants: { id: string; label: string; stock: number; active: boolean }[];
}
export interface InventoryMeta {
  page: number;
  pageSize: number;
  total: number;
  lowThreshold: number;
  counts: { products: number; low: number; out: number; waiting: number };
}
/** PATCH /admin/inventory/:productId body (prototype api-spec): set the stock of one size, or "all". */
export interface InventoryUpdate {
  /** "all" = every size of the product */
  variantId: string;
  stock: number;
  reason?: string;
}
export interface InventoryUpdateResult {
  productId: string;
  stock: number;
  alertsSent: number;
}

// ---------------------------------------------------------------- marketing
/** Automatic promotion (prototype api-spec admin.promotions.save): % off, buy X get Y free, spend RM X save RM Y. */
export type PromotionType = "percent" | "bxgy" | "threshold";
export interface PromotionInput {
  name: string;
  type: PromotionType;
  /** % off a whole category ("" = none) */
  category: string;
  productIds: string[];
  /** % off, or RM saved for threshold */
  value: number;
  /** minimum spend (threshold) */
  min: number;
  buy: number;
  get: number;
  startsAt: string;
  endsAt: string;
  active: boolean;
}
export interface PromotionAdmin extends PromotionInput {
  id: string;
  /** older records may use "fixed" (RM off each) or "bogo" */
  legacyType?: "fixed" | "bogo";
  state?: "live" | "scheduled" | "ended" | "off";
}

export type CouponType = "percent" | "fixed" | "shipping";
/** PUT /admin/coupons/:code body (prototype): `maxUses` = uses per customer. */
export interface CouponInput {
  title: string;
  label: string;
  type: CouponType;
  value: number;
  min: number;
  maxUses: number;
  expiresAt: string;
  /** true when creating (409 CODE_TAKEN if the code exists) */
  isNew?: boolean;
}
export interface CouponAdmin extends Omit<CouponInput, "isNew"> {
  code: string;
  used: number;
  state: "active" | "used-up" | "expired" | "upcoming" | "off";
  /** added by admin (prototype `custom`); built-in demo coupons can't be deleted */
  custom: boolean;
}

export type BannerInput = Omit<Banner, "id" | "sort">;
export interface BannerTheme {
  id: string;
  label: string;
}

// ---------------------------------------------------------------- content
export interface PageVersion {
  at: string;
  by: string;
  title: string;
  body: string;
  i18n?: Partial<Record<LangCode, { title?: string; body?: string }>>;
}
export interface ContentPage {
  slug: string;
  title: string;
  body: string;
  i18n?: Partial<Record<LangCode, { title?: string; body?: string }>>;
  updatedAt?: string;
  versions?: PageVersion[];
}
export interface FaqItem {
  q: string;
  a: string;
  i18n?: Partial<Record<LangCode, { q?: string; a?: string }>>;
}

// ---------------------------------------------------------------- reviews
export interface AdminReview extends Review {
  productName: string;
  productImage?: string | null;
}
export interface ReviewsMeta {
  page: number;
  pageSize: number;
  total: number;
  counts: { all: number; published: number; average: number; unreplied: number; low: number; photos: number; hidden: number };
}

// ---------------------------------------------------------------- delivery
export interface ShippingMethodSetting {
  id: string;
  group: "delivery" | "pickup" | "collect";
  icon?: string;
  label: string;
  detail?: string;
  fee: number;
  freeOver: number | null;
  enabled?: boolean;
}
export interface ZoneSetting {
  id: string;
  name: string;
  areas: string;
  ranges: [number, number][];
  days: number[];
  fees: Record<string, number | null>;
  freeOver: number | null;
  leadDays: number;
}
export interface DeliverySettings {
  shipping: ShippingMethodSetting[];
  zones: ZoneSetting[];
  windowDays: number;
  orderCutoffHour: number;
  expressCutoffHour: number;
  holidays: Record<string, string>;
  closures: Record<string, string>;
  scheduledWindows: string[];
  special: { daysAhead: number; slots: string[]; handling: { id: string; label: string }[] };
  pickupStores: { id: string; name: string; address: string; hours?: string }[];
  pickupSlots: string[];
  slotCapacity: number;
}
