/*
 * Shared API models: the contract in prototype/js/api-spec.js (models section).
 * Domain-specific request/response types live next to their hooks in src/features/<domain>/api.ts.
 * Money is MYR as a number with 2 decimals; dates are ISO 8601 strings.
 */

export type Lang = "en" | "zh" | "ms";

export interface PageMeta {
  page: number;
  pageSize: number;
  total: number;
}

// ---- identity ----
export interface User {
  id: string;
  name: string;
  email: string;
  phone: string;
  lang: Lang;
  createdAt?: string;
  /** staff only */
  role?: string;
  permissions?: string[];
}

export interface Session {
  user: User;
  token: string;
  expiresAt: string;
  refreshToken?: string;
  refreshExpiresAt?: string;
  /** true for staff sessions (admin back office) */
  admin?: boolean;
}

// ---- addresses & delivery ----
export interface Zone {
  id: string;
  name: string;
}

export interface AddressInput {
  label: string;
  fullName: string;
  phone: string;
  line1: string;
  line2?: string;
  city: string;
  state: string;
  postcode: string;
  preferred?: boolean;
}

export interface Address extends AddressInput {
  id: string;
  zone?: Zone | null;
}

export interface DeliveryMethod {
  id: string;
  label: string;
  group: "delivery" | "pickup";
  fee: number;
  /** the zone's list price before free-delivery rules (the method's default fee without a zone) */
  baseFee?: number | null;
  available: boolean;
  freeOver?: number | null;
  note?: string;
  icon?: string;
  detail?: string;
}

export interface Location {
  name: string;
  area?: string;
  postcode: string;
  popular?: boolean;
}

export interface PickupStore {
  id: string;
  name: string;
  address: string;
  hours?: string;
}

// ---- catalogue ----
export interface Subcategory {
  id: string;
  label: string;
  emoji?: string;
  productCount?: number;
}

export interface Category {
  id: string;
  label: string;
  emoji?: string;
  image?: string;
  tint?: string;
  subcategories: Subcategory[];
}

export interface OptionChoice {
  label: string;
  price: number;
}

export interface OptionGroup {
  id: string;
  label: string;
  type: "single" | "multi";
  choices: OptionChoice[];
}

export interface Variant {
  id: string;
  label: string;
  grams?: number;
  price: number;
  stock?: number;
  compareAt?: number | null;
}

export interface ProductSummary {
  id: string; // slug
  name: string;
  category: string;
  subcategory?: string;
  image?: string | null;
  emoji?: string;
  tint?: string;
  price: number;
  compareAt?: number | null;
  unitLabel?: string;
  pricePer100g?: number | null;
  inStock: boolean;
  isNew?: boolean;
  rating?: number;
  reviewCount?: number;
  hasOptions?: boolean;
}

export interface Product extends ProductSummary {
  description?: string;
  images: string[];
  cutImages?: Record<string, string>;
  tags?: string[];
  specs?: Record<string, string>;
  info?: { nutrition?: string; served?: string; storage?: string };
  variants: Variant[];
  optionGroups: OptionGroup[];
  vendorId?: string;
  soldByWeight?: boolean;
}

// ---- cart & totals ----
export type Substitution = "similar" | "call" | "refund";

export interface PromotionApplied {
  id: string;
  name: string;
  amount: number;
}

export interface Totals {
  itemCount: number;
  subtotal: number;
  discount: number;
  promotions: PromotionApplied[];
  promoTotal: number;
  shipping: number | null;
  shippingSaved?: number;
  sst: number;
  taxRate?: number;
  pointsUsed: number;
  pointsAmount: number;
  walletAmount: number;
  total: number;
  weightHold?: number;
  pointsToEarn?: number;
  freeOver?: number | null;
  amountToFreeShipping?: number | null;
  currency?: "MYR";
}

export interface CartLine {
  key: string;
  productId: string;
  variantId: string;
  cut?: string | null;
  addons?: string[];
  qty: number;
  selected: boolean;
  unitPrice: number;
  optionsExtra: number;
  lineTotal: number;
  soldByWeight?: boolean;
  estGrams?: number | null;
  substitution?: Substitution;
  promotion?: string | null;
  stock?: number | null;
  /** chosen cut / add-ons with their option group and price ("Cutting Type: Fillet +RM6.00") */
  options?: { label: string; group?: string | null; price: number }[];
  product: { id: string; name: string; image?: string | null; emoji?: string; variantLabel: string; maxQty?: number; /** has options or several sizes: the line can be edited on the product page */ canEdit?: boolean };
}

export interface Cart {
  id: string;
  lines: CartLine[];
  coupon?: string | null;
  substitutionDefault?: Substitution;
  usePoints?: boolean;
  useWallet?: boolean;
  totals: Totals | null;
  warnings?: string[];
  updatedAt?: string;
}

// ---- promotions ----
export interface Promo {
  code: string;
  title: string;
  label: string;
  type: "percent" | "fixed" | "shipping";
  value: number;
  min: number;
  maxUses?: number;
  used?: number;
  remaining?: number;
  expiresAt?: string;
  state: "active" | "used" | "expired" | "upcoming";
}

// ---- orders ----
export type OrderStatus = "ordered" | "confirmed" | "packed" | "in_transit" | "delivered" | "canceled";
export type CustomerOrderStatus = "unpaid" | "processing" | "shipping" | "delivered" | "canceled";

export interface OrderItem {
  productId: string;
  name: string;
  image?: string | null;
  variant: string;
  cut?: string | null;
  addons?: string[];
  qty: number;
  unitPrice: number;
  unitExtra: number;
  lineTotal: number;
  weighed?: boolean;
  estGrams?: number | null;
  actualGrams?: number | null;
  substitution?: Substitution;
  outcome?: "as-ordered" | "substituted" | "unavailable" | null;
  substituteName?: string;
  finalTotal?: number | null;
}

export interface Fulfilment {
  type: "delivery" | "pickup";
  method: string;
  date?: string | null;
  slot?: string | null;
  address?: Address | null;
  store?: PickupStore | null;
  zone?: Zone | null;
  handling?: string[];
  note?: string;
}

export interface OrderPayment {
  status: "unpaid" | "pending" | "paid" | "cod_due" | "failed" | "refunded" | "partially_refunded";
  method: string;
  paidAt?: string | null;
}

export interface OrderHistoryEntry {
  status: OrderStatus;
  at: string;
  by?: string;
  note?: string | null;
}

export interface RefundRecord {
  id: string;
  amount: number;
  to: "original" | "wallet";
  reason?: string;
  at: string;
  status: "processing" | "completed";
}

export interface Adjustment {
  at: string;
  amount: number;
  by?: string;
  note?: string;
  charged?: number;
}

export interface Tracking {
  number: string;
  carrier?: string;
  driver?: { name: string; phone: string; vehicle?: string; photo?: string } | null;
  collectionCode?: string | null;
}

export interface EInvoice {
  name: string;
  tin: string;
  idNo?: string;
  email: string;
  address?: string;
  status: "requested" | "issued" | "rejected";
  uin?: string | null;
  issuedAt?: string | null;
}

export interface Order {
  id: string; // order number, e.g. DM-888801
  status: OrderStatus;
  statusLabel?: string;
  customerStatus?: CustomerOrderStatus;
  payment: OrderPayment;
  paymentMethod?: { type: PaymentType; bank?: string; card?: string; wallet?: string };
  createdAt: string;
  items: OrderItem[];
  totals: Totals;
  coupon?: string | null;
  fulfilment: Fulfilment;
  contact: { fullName: string; email: string; phone: string };
  tracking?: Tracking | null;
  canCancel?: boolean;
  hold?: number;
  holdReleased?: boolean;
  pointsToEarn?: number;
  pointsCredited?: number;
  einvoice?: EInvoice | null;
  adjustments?: Adjustment[];
  refunds?: RefundRecord[];
  notes?: { text: string; by: string; at: string }[];
  history?: OrderHistoryEntry[];
  consent?: { pdpa: boolean; marketing: boolean };
  finalTotal?: number | null;
}

export interface OrderSummary {
  id: string;
  status: OrderStatus;
  customerStatus?: CustomerOrderStatus;
  createdAt: string;
  total: number;
  itemCount: number;
  firstItem?: { name: string; image?: string | null };
  paymentStatus?: OrderPayment["status"];
  fulfilment?: { type: string; method: string; date?: string | null; slot?: string | null };
}

// ---- payments (Malaysia) ----
/** fpx = FPX online banking, card = Visa/Mastercard, ewallet = TNG / GrabPay / ShopeePay / Boost, cod = cash on delivery */
export type PaymentType = "fpx" | "card" | "ewallet" | "cod";

// ---- reviews ----
export interface ReviewComment {
  id: string;
  author: string;
  text: string;
  at: string;
  staff?: boolean;
}

export interface Review {
  id: string;
  productId: string;
  author: string;
  rating: number;
  title?: string;
  text: string;
  photos: string[];
  date: string;
  verified?: boolean;
  helpful: number;
  status?: "published" | "hidden" | "pending";
  reply?: { text: string; at: string; by: string } | null;
  comments: ReviewComment[];
  mine?: boolean;
  votedHelpful?: boolean;
}

export interface ReviewSummary {
  average: number;
  count: number;
  distribution: Record<"1" | "2" | "3" | "4" | "5", number>;
  withPhotos?: number;
}

// ---- content ----
export interface Banner {
  id: string;
  title: string;
  text?: string;
  cta?: string;
  href?: string;
  theme?: string;
  image?: string | null;
  active: boolean;
  startsAt?: string;
  endsAt?: string;
  sort?: number;
}
