/* Mock handlers: cart.*, promos.apply/remove, checkout.applyRewards. Exports addLinesToCart (orders.reorder) and cartView. */
import type { RequestHandler } from "msw";
import type { Cart, CartLine, Lang, Promo, Substitution } from "@/api/types";
import { nowIso, persist } from "../db";
import { body, cartKey, currentUser, invalid, lang, notFound, ok, problem as httpProblem, query, requireCustomer, route, rule } from "../http";
import { findProduct, liveVariants, orders, productName, term, type MockUser, type SeedProduct, type SeedVariant } from "../shared";
import {
  carts,
  coupons,
  deliveryConfig,
  loyaltySettings,
  pointsBalance,
  promotions,
  walletBalance,
  zoneForPostcode,
  type CartLineRecord,
  type CartRecord,
  type CouponRecord,
} from "../shared-commerce";
import { computeTotals, couponProblem, couponState, maxQtyFor, type PricingLine, type PricingMethod, type PricingResult } from "./pricing-rules";

const SUBS: Substitution[] = ["similar", "call", "refund"];
export const lineKey = (productId: string, variantId: string, cut: string | null | undefined, addons: string[] = []) =>
  [productId, variantId, cut ?? "", [...addons].sort().join("+")].join("|");

// ---------------------------------------------------------------- simulated outages (dev only)
/** localStorage "dm.mock.down" = "pricing,promotions" simulates a dependency outage in the cart. */
function down(service: "pricing" | "promotions"): boolean {
  try {
    return (localStorage.getItem("dm.mock.down") ?? "").split(",").map((s) => s.trim()).includes(service);
  } catch {
    return false;
  }
}

// ---------------------------------------------------------------- carts
function newCart(id: string): CartRecord {
  return { id, lines: [], coupon: null, substitutionDefault: "similar", usePoints: false, useWallet: false, updatedAt: nowIso() };
}

export const findCart = (id: string | null | undefined) => (id ? carts().find((c) => c.id === id) : undefined);

/**
 * The shopper's cart: c-<customerId> for customers (a guest cart sent in X-Cart-Id is merged into it once),
 * the X-Cart-Id cart for guests (created when missing).
 */
export function resolveCart(request: Request): CartRecord {
  const user = currentUser(request);
  const headerId = request.headers.get("X-Cart-Id");
  if (user?.kind === "customer") {
    const id = `c-${user.id}`;
    let cart = findCart(id);
    if (!cart) {
      cart = newCart(id);
      carts().push(cart);
    }
    const guest = headerId && headerId !== id ? findCart(headerId) : undefined;
    if (guest && guest.lines.length) {
      mergeLines(cart, guest.lines);
      if (!cart.coupon && guest.coupon) cart.coupon = guest.coupon;
      guest.lines = [];
      guest.coupon = null;
      touch(cart);
    }
    persist();
    return cart;
  }
  const key = cartKey(request);
  let cart = findCart(key);
  if (!cart) {
    cart = newCart(`g-${crypto.randomUUID()}`);
    carts().push(cart);
    persist();
  }
  return cart;
}

const touch = (cart: CartRecord) => {
  cart.updatedAt = nowIso();
  persist();
};

function mergeLines(cart: CartRecord, lines: CartLineRecord[]) {
  for (const l of lines) {
    const v = findVariant(findProduct(l.productId), l.variantId);
    const max = maxQtyFor(v?.stock);
    if (!v || max === 0) continue;
    const existing = cart.lines.find((x) => x.key === l.key);
    if (existing) existing.qty = Math.min(existing.qty + l.qty, max);
    else cart.lines.push({ ...l, qty: Math.min(l.qty, max) });
  }
}

/** Only live variants (admin can switch a variant off with active: false). */
const findVariant = (p: SeedProduct | undefined, variantId: string): SeedVariant | undefined => (p ? liveVariants(p).find((v) => v.id === variantId) : undefined);

/** Price of the chosen cut + add-ons (option choices by label). */
export function optionsExtra(p: SeedProduct, cut: string | null | undefined, addons: string[]): number {
  const labels = [cut, ...addons].filter((x): x is string => !!x);
  let extra = 0;
  for (const label of labels) {
    for (const g of p.optionGroups ?? []) {
      const c = g.choices.find((x) => x.label === label);
      if (c) {
        extra += c.price;
        break;
      }
    }
  }
  return Math.round(extra * 100) / 100;
}

/** Chosen cut / add-ons with their group label and price (prototype optionTags()). */
export function chosenOptions(p: SeedProduct, cut: string | null | undefined, addons: string[], lng: Lang = "en") {
  return [cut, ...addons]
    .filter((x): x is string => !!x)
    .map((label) => {
      const g = (p.optionGroups ?? []).find((x) => x.choices.some((c) => c.label === label));
      return { label: term(label, lng), group: g ? term(g.label, lng) : null, price: g?.choices.find((c) => c.label === label)?.price ?? 0 };
    });
}

/**
 * Adds lines to a cart like the prototype's addToCart (same key → quantities add up, capped at stock and 10).
 * Used by orders.reorder. Lines that are out of stock or unknown are skipped.
 */
export function addLinesToCart(
  cartId: string,
  lines: { productId: string; variantId: string; qty: number; cut?: string | null; addons?: string[] }[],
): CartRecord {
  let cart = findCart(cartId);
  if (!cart) {
    cart = newCart(cartId);
    carts().push(cart);
  }
  for (const l of lines) {
    const p = findProduct(l.productId);
    const v = findVariant(p, l.variantId);
    const max = maxQtyFor(v?.stock);
    if (!p || !v || max === 0) continue;
    const addons = [...new Set(l.addons ?? [])].sort();
    const key = lineKey(l.productId, l.variantId, l.cut, addons);
    const existing = cart.lines.find((x) => x.key === key);
    const qty = Math.max(1, Math.floor(l.qty || 1));
    if (existing) {
      existing.qty = Math.min(existing.qty + qty, max);
      existing.selected = true;
    } else {
      cart.lines.push({ key, productId: l.productId, variantId: l.variantId, cut: l.cut || null, addons, qty: Math.min(qty, max), selected: true, substitution: cart.substitutionDefault });
    }
  }
  touch(cart);
  return cart;
}

// ---------------------------------------------------------------- pricing
export interface EnrichedLine {
  record: CartLineRecord;
  product: SeedProduct;
  variant: SeedVariant;
  optionsExtra: number;
  unitPrice: number;
  lineTotal: number;
}

export function enrichLines(cart: CartRecord, keys?: string[]): EnrichedLine[] {
  const out: EnrichedLine[] = [];
  for (const record of cart.lines) {
    if (keys ? !keys.includes(record.key) : false) continue;
    const product = findProduct(record.productId);
    const variant = findVariant(product, record.variantId);
    if (!product || !variant) continue;
    const extra = optionsExtra(product, record.cut, record.addons);
    const unitPrice = Math.round((variant.price + extra) * 100) / 100;
    out.push({ record, product, variant, optionsExtra: extra, unitPrice, lineTotal: Math.round(unitPrice * record.qty * 100) / 100 });
  }
  return out;
}

export const toPricingMethod = (m: { id: string; group: string; fee: number; freeOver: number | null }): PricingMethod => ({
  id: m.id,
  group: m.group === "delivery" ? "delivery" : "pickup",
  fee: m.fee,
  freeOver: m.freeOver,
});

export const couponUses = (c: CouponRecord, user: MockUser | null) => c.usage[user?.id ?? "guest"] ?? 0;
/** Uses by everyone (maxUses is the total limit). */
export const couponUsesTotal = (c: CouponRecord) => Object.values(c.usage).reduce((s, n) => s + n, 0);
/** firstOrderOnly: the customer has no earlier non-canceled orders. */
export const hasOrdered = (user: MockUser | null) => !!user && orders().some((o) => o.customerId === user.id && o.status !== "canceled");

export function activePromotions(now = new Date()) {
  // blank start / end = open-ended, as in the prototype
  return promotions().filter((p) => p.active && (!p.startsAt || new Date(p.startsAt) <= now) && (!p.endsAt || now <= new Date(p.endsAt)));
}

export interface PriceContext {
  user: MockUser | null;
  postcode?: string | null;
  /** delivery method id; null = not chosen ("calculated at checkout") */
  methodId?: string | null;
  /** only these lines (default: the selected lines) */
  lineKeys?: string[];
  usePoints?: boolean;
  useWallet?: boolean;
}

export interface PricedCart {
  result: PricingResult | null;
  lines: EnrichedLine[];
  warnings: string[];
  coupon: CouponRecord | null;
}

/** Totals for a cart, for the cart page, the checkout summary and orders.create. */
export function priceCart(cart: CartRecord, ctx: PriceContext): PricedCart {
  const warnings: string[] = [];
  const selected = enrichLines(cart, ctx.lineKeys ?? cart.lines.filter((l) => l.selected).map((l) => l.key));
  const cfg = deliveryConfig();
  const zone = ctx.postcode ? zoneForPostcode(ctx.postcode) : null;
  const standard = cfg.shipping.find((m) => m.id === "standard" && m.enabled !== false) ?? cfg.shipping.find((m) => m.id === "standard");
  const method = ctx.methodId ? cfg.shipping.find((m) => m.id === ctx.methodId && m.enabled !== false) : null;

  let coupon: CouponRecord | null = null;
  if (cart.coupon) {
    const c = coupons().find((x) => x.code === cart.coupon) ?? null;
    const subtotal = selected.reduce((s, l) => s + l.lineTotal, 0);
    const problem = couponProblem({ coupon: c, used: c ? couponUses(c, ctx.user) : 0, usedTotal: c ? couponUsesTotal(c) : 0, subtotal, now: new Date(), hasOrdered: hasOrdered(ctx.user), ignoreMinSpend: true });
    if (problem) warnings.push(problem.message);
    else coupon = c;
  }

  if (down("pricing")) {
    warnings.push("We can't calculate prices right now. Your items are safe; totals will be back shortly.");
    return { result: null, lines: selected, warnings, coupon };
  }
  const promosDown = down("promotions");
  if (promosDown) warnings.push("Promotions are temporarily unavailable. Prices are shown without automatic discounts.");

  const ls = loyaltySettings();
  const isCustomer = ctx.user?.kind === "customer";
  const pricingLines: PricingLine[] = selected.map((l) => ({ productId: l.product.id, category: l.product.category, qty: l.record.qty, unitPrice: l.unitPrice, weighed: !!l.variant.grams }));
  const result = computeTotals({
    lines: pricingLines,
    coupon: coupon ? { code: coupon.code, type: coupon.type, value: coupon.value, min: coupon.min } : null,
    promotions: promosDown ? [] : activePromotions(),
    method: method ? toPricingMethod(method) : null,
    zone,
    standard: standard ? toPricingMethod(standard) : null,
    rewards: isCustomer
      ? { isCustomer, usePoints: ctx.usePoints ?? cart.usePoints, useWallet: ctx.useWallet ?? cart.useWallet, pointsBalance: pointsBalance(ctx.user!.id), walletBalance: walletBalance(ctx.user!.id) }
      : null,
    settings: { pointValue: ls.pointValue, minPointsToRedeem: ls.minPointsToRedeem, maxRedeemRatio: ls.maxRedeemRatio, pointsPerRinggit: ls.pointsPerRinggit },
  });
  if (coupon && !result.couponApplied && result.totals.subtotal > 0 && result.totals.subtotal < coupon.min)
    warnings.push(`Add RM${(coupon.min - result.totals.subtotal).toFixed(2)} more to use ${coupon.code}.`);
  return { result, lines: selected, warnings, coupon };
}

function stockWarnings(cart: CartRecord, lng: Lang): string[] {
  const out: string[] = [];
  for (const l of cart.lines) {
    const p = findProduct(l.productId);
    const v = findVariant(p, l.variantId);
    if (!p || !v) {
      out.push("An item in your cart is no longer sold and was left out.");
      continue;
    }
    const stock = v.stock ?? 0;
    const name = productName(p, lng).split("|")[0].trim();
    if (stock <= 0) out.push(`${name} (${v.label}) is now out of stock.`);
    else if (stock < l.qty) out.push(`${name} (${v.label}): only ${stock} left. Update your cart.`);
  }
  return out;
}

/** The API's Cart view: lines with product info, and totals for the selected lines. */
export function cartView(cart: CartRecord, request: Request): Cart {
  const user = currentUser(request);
  const q = query(request);
  const lng = lang(request);
  const postcode = q.get("postcode");
  const methodId = q.get("method");
  const priced = priceCart(cart, { user: user?.kind === "customer" ? user : null, postcode, methodId });
  const all = enrichLines(cart);
  const lines: CartLine[] = all.map((l) => ({
    key: l.record.key,
    productId: l.product.id,
    variantId: l.variant.id,
    cut: l.record.cut,
    addons: l.record.addons,
    qty: l.record.qty,
    selected: l.record.selected,
    unitPrice: l.unitPrice,
    optionsExtra: l.optionsExtra,
    lineTotal: l.lineTotal,
    soldByWeight: !!l.variant.grams,
    estGrams: l.variant.grams ? l.variant.grams * l.record.qty : null,
    substitution: l.record.substitution,
    promotion: activePromotions().find((p) => p.products.includes(l.product.id) || p.categories.includes(l.product.category))?.name ?? null,
    stock: l.variant.stock ?? 0,
    options: chosenOptions(l.product, l.record.cut, l.record.addons, lng),
    product: {
      id: l.product.id,
      name: productName(l.product, lng),
      image: (l.record.cut && l.product.cutImages?.[l.record.cut]) || (l.product.images?.[0] ?? null),
      emoji: l.product.emoji,
      variantLabel: l.variant.label,
      maxQty: maxQtyFor(l.variant.stock),
      canEdit: (l.product.optionGroups ?? []).length > 0 || liveVariants(l.product).length > 1,
    },
  }));
  return {
    id: cart.id,
    lines,
    coupon: cart.coupon,
    substitutionDefault: cart.substitutionDefault,
    usePoints: cart.usePoints,
    useWallet: cart.useWallet,
    totals: priced.result?.totals ?? null,
    warnings: [...stockWarnings(cart, lng), ...priced.warnings],
    updatedAt: cart.updatedAt,
  };
}

/** Cart response with the X-Cart-Id header (guests keep it and send it back). */
function cartResponse(cart: CartRecord, request: Request, status = 200) {
  return ok(cartView(cart, request), { status, headers: { "X-Cart-Id": cart.id } });
}

export function promoView(c: CouponRecord, user: MockUser | null): Promo {
  const used = couponUses(c, user);
  const max = c.perCustomer ?? c.maxUses;
  const state = couponState({ coupon: c, used, usedTotal: couponUsesTotal(c), subtotal: 0, now: new Date(), hasOrdered: hasOrdered(user) });
  return {
    code: c.code,
    title: c.title || c.label,
    label: c.label,
    type: (c.type as string) === "freeship" ? "shipping" : c.type,
    value: c.value,
    min: c.min,
    maxUses: max,
    used,
    remaining: Math.max(0, max - used),
    expiresAt: c.expiresAt,
    state,
  };
}

// ---------------------------------------------------------------- handlers
/** Line keys arrive URL-encoded ("a|500g|Fillet|"). */
const paramKey = (k: unknown) => {
  try {
    return decodeURIComponent(String(k));
  } catch {
    return String(k);
  }
};
const SUB_OK = (s: unknown): s is Substitution => SUBS.includes(s as Substitution);

export const handlers: RequestHandler[] = [
  route("cart.get", ({ request }) => cartResponse(resolveCart(request), request)),

  route("cart.addItem", async ({ request }) => {
    const b = await body<{ productId?: string; variantId?: string; qty?: number; cut?: string | null; addons?: string[] }>(request);
    const p = b.productId ? findProduct(b.productId) : undefined;
    if (!p) return notFound("product", b.productId);
    const v = findVariant(p, b.variantId ?? liveVariants(p)[0]?.id ?? "");
    if (!v) return notFound("variant", b.variantId);
    if ((v.stock ?? 0) <= 0) return rule("OUT_OF_STOCK", "Sorry, out of stock.");
    const cart = resolveCart(request);
    const addons = [...new Set(b.addons ?? [])].sort();
    const key = lineKey(p.id, v.id, b.cut, addons);
    const max = maxQtyFor(v.stock);
    const existing = cart.lines.find((l) => l.key === key);
    if ((existing?.qty ?? 0) >= max) return rule("MAX_QTY", `You already have the maximum (${max}) of this item.`);
    addLinesToCart(cart.id, [{ productId: p.id, variantId: v.id, qty: Math.max(1, Number(b.qty) || 1), cut: b.cut ?? null, addons }]);
    return cartResponse(cart, request, 201);
  }),

  route("cart.updateItem", async ({ request, params }) => {
    const cart = resolveCart(request);
    const key = paramKey(params.key);
    const i = cart.lines.findIndex((l) => l.key === key);
    if (i < 0) return rule404();
    const b = await body<{ qty?: number; variantId?: string; cut?: string | null; addons?: string[] }>(request);
    const old = cart.lines[i];
    const p = findProduct(old.productId);
    const variantId = b.variantId ?? old.variantId;
    const v = findVariant(p, variantId);
    if (!p || !v) return notFound("variant", variantId);
    const qty = b.qty == null ? old.qty : Math.floor(Number(b.qty));
    if (qty < 1) {
      cart.lines.splice(i, 1);
      touch(cart);
      return cartResponse(cart, request);
    }
    if ((v.stock ?? 0) <= 0) return rule("OUT_OF_STOCK", "Sorry, out of stock.");
    const cut = b.cut === undefined ? old.cut : b.cut || null;
    const addons = [...new Set(b.addons ?? old.addons)].sort();
    const newKey = lineKey(p.id, v.id, cut, addons);
    const max = maxQtyFor(v.stock);
    const other = cart.lines.find((l, j) => j !== i && l.key === newKey);
    if (other) {
      other.qty = Math.min(other.qty + qty, max);
      other.selected = true;
      cart.lines.splice(i, 1);
    } else {
      cart.lines[i] = { ...old, key: newKey, variantId: v.id, cut, addons, qty: Math.min(qty, max) };
    }
    touch(cart);
    return cartResponse(cart, request);
  }),

  route("cart.removeItem", ({ request, params }) => {
    const cart = resolveCart(request);
    cart.lines = cart.lines.filter((l) => l.key !== paramKey(params.key));
    touch(cart);
    return cartResponse(cart, request);
  }),

  route("cart.selectItems", async ({ request }) => {
    const cart = resolveCart(request);
    const b = await body<{ keys?: string[]; selected?: boolean; all?: boolean }>(request);
    const on = b.selected !== false;
    cart.lines.forEach((l) => {
      if (b.all || (b.keys ?? []).includes(l.key)) l.selected = on;
    });
    touch(cart);
    return cartResponse(cart, request);
  }),

  route("cart.clear", ({ request }) => {
    const cart = resolveCart(request);
    cart.lines = [];
    cart.coupon = null;
    touch(cart);
    return cartResponse(cart, request);
  }),

  route("cart.substitution", async ({ request, params }) => {
    const cart = resolveCart(request);
    const line = cart.lines.find((l) => l.key === paramKey(params.key));
    if (!line) return rule404();
    const { substitution } = await body<{ substitution?: string }>(request);
    if (!SUB_OK(substitution)) return invalid({ substitution: "Choose similar, call or refund." });
    line.substitution = substitution;
    touch(cart);
    return cartResponse(cart, request);
  }),

  route("cart.subDefault", async ({ request }) => {
    const cart = resolveCart(request);
    const { substitution } = await body<{ substitution?: string }>(request);
    if (!SUB_OK(substitution)) return invalid({ substitution: "Choose similar, call or refund." });
    // lines still on the old default follow the new default
    cart.lines.forEach((l) => {
      if (l.substitution === cart.substitutionDefault) l.substitution = substitution;
    });
    cart.substitutionDefault = substitution;
    touch(cart);
    return ok({ substitutionDefault: substitution, cart: cartView(cart, request) }, { headers: { "X-Cart-Id": cart.id } });
  }),

  route("promos.apply", async ({ request }) => {
    const cart = resolveCart(request);
    const user = currentUser(request);
    const customer = user?.kind === "customer" ? user : null;
    const code = String((await body<{ code?: string }>(request)).code ?? "").trim().toUpperCase();
    const c = coupons().find((x) => x.code === code) ?? null;
    const subtotal = enrichLines(cart, cart.lines.filter((l) => l.selected).map((l) => l.key)).reduce((s, l) => s + l.lineTotal, 0);
    const problem = couponProblem({ coupon: c, used: c ? couponUses(c, customer) : 0, usedTotal: c ? couponUsesTotal(c) : 0, subtotal, now: new Date(), hasOrdered: hasOrdered(customer) });
    if (problem) {
      if (problem.reason === "PROMO_NOT_FOUND") return httpProblem(404, "NOT_FOUND", "PROMO_NOT_FOUND", problem.message);
      return rule(problem.reason, problem.message);
    }
    cart.coupon = code;
    touch(cart);
    const promo = promoView(c!, customer);
    return ok({ cart: cartView(cart, request), promo, message: `${promo.title} applied. Use ${(promo.used ?? 0) + 1} of ${promo.maxUses}.` }, { headers: { "X-Cart-Id": cart.id } });
  }),

  route("promos.remove", ({ request }) => {
    const cart = resolveCart(request);
    cart.coupon = null;
    touch(cart);
    return cartResponse(cart, request);
  }),

  route("checkout.applyRewards", async ({ request }) => {
    const user = requireCustomer(request);
    const cart = resolveCart(request);
    const b = await body<{ usePoints?: boolean; useWallet?: boolean }>(request);
    const ls = loyaltySettings();
    const balance = pointsBalance(user.id);
    if (b.usePoints && balance < ls.minPointsToRedeem) return rule("POINTS_TOO_FEW", `You can use points from ${ls.minPointsToRedeem}.`);
    if (b.usePoints !== undefined) cart.usePoints = !!b.usePoints;
    if (b.useWallet !== undefined) cart.useWallet = !!b.useWallet && walletBalance(user.id) > 0;
    touch(cart);
    const view = cartView(cart, request);
    return ok({
      totals: view.totals,
      points: { balance, usable: Math.min(Math.floor(balance * ls.pointValue) / ls.pointValue, balance), value: ls.pointValue, min: ls.minPointsToRedeem },
      wallet: { balance: walletBalance(user.id) },
      cart: view,
    }, { headers: { "X-Cart-Id": cart.id } });
  }),
];

function rule404() {
  return httpProblem(404, "NOT_FOUND", "NOT_FOUND", "That item is no longer in your cart.");
}
