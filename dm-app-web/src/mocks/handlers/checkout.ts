/* Mock handlers: checkout.validate, orders.create. */
import type { RequestHandler } from "msw";
import type { Address, AddressInput, Fulfilment, Order, OrderItem, PaymentType, PickupStore } from "@/api/types";
import { defineSlice, nextId, nowIso, persist } from "../db";
import { body, created, currentUser, invalid, ok, problem, route, rule } from "../http";
import { liveVariants, orders, products, productName, type MockUser, type OrderRecord } from "../shared";
import { addresses, coupons, deliveryConfig, points, wallets, zoneForPostcode, type CartRecord, type Zone } from "../shared-commerce";
import { couponUses, priceCart, resolveCart, cartView, type PricedCart } from "./cart";
// coupon limits (maxUses total, perCustomer, firstOrderOnly) are re-checked by priceCart before an order uses a coupon
import { dayStateWithSlots, expressStatus, isoDate, isValidPostcode, nextAvailable, pickupDates, slotStatus } from "./delivery-rules";
import { needsDate, ruleConfig, slotsFor, zoneView } from "./delivery";
import { codAllowed, PRICING_DEFAULTS } from "./pricing-rules";
import { EWALLETS, FPX_BANKS, paymentLabel, savedCards } from "./payments";
import { customerStatus, nextStep, orderView, statusLabel } from "./order-view";

// ---------------------------------------------------------------- request shapes
export interface FulfilmentInput {
  type?: "delivery" | "pickup";
  method?: string;
  date?: string | null;
  slot?: string | null;
  addressId?: string | null;
  address?: Partial<AddressInput> | null;
  storeId?: string | null;
  handling?: string[];
  notes?: string;
}
export interface CheckoutInput {
  fulfilment?: FulfilmentInput;
  contact?: { fullName?: string; email?: string; phone?: string };
  note?: string;
  lineKeys?: string[];
}
export interface OrderInput extends CheckoutInput {
  payment?: { type?: PaymentType; bank?: string; wallet?: string; cardId?: string; card?: string };
  usePoints?: boolean;
  useWallet?: boolean;
  einvoice?: { name?: string; tin?: string; idNo?: string; email?: string; address?: string; saveProfile?: boolean } | null;
  consent?: { pdpa?: boolean; marketing?: boolean };
  substitutionDefault?: string;
  idempotencyKey?: string;
  /** the total the shopper saw; a different total fails with PRICE_CHANGED */
  expectedTotal?: number;
}

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const TIN = /^[A-Z]{1,2}\d{8,11}$/i;
/** prototype validateDetails(): digits, spaces and dashes, optional leading + */
export const PHONE = /^[+\d][\d\s-]{6,}$/;

interface Checked {
  user: MockUser | null;
  cart: CartRecord;
  lineKeys: string[];
  fulfilment: Fulfilment;
  zone: Zone | null;
  methodId: string;
  postcode: string | null;
  priced: PricedCart;
  contact: { fullName: string; email: string; phone: string };
}

const fail = (r: Response): never => {
  throw r;
};

/** Everything checkout.validate checks; throws the problem Response (route() returns it). */
export function checkCheckout(request: Request, b: CheckoutInput, overrides: { usePoints?: boolean; useWallet?: boolean; checkStock?: boolean } = {}): Checked {
  const user = currentUser(request);
  if (user?.kind === "staff") fail(problem(403, "FORBIDDEN", "FORBIDDEN", "Staff accounts can't place orders. Log in as a customer."));
  const customer = user?.kind === "customer" ? user : null;
  const cart = resolveCart(request);
  const f = b.fulfilment ?? {};
  const type = f.type === "pickup" ? "pickup" : "delivery";
  const fields: Record<string, string> = {};

  const contact = { fullName: String(b.contact?.fullName ?? "").trim(), email: String(b.contact?.email ?? "").trim(), phone: String(b.contact?.phone ?? "").trim() };
  if (!contact.fullName) fields["contact.fullName"] = "Full name is required.";
  if (!EMAIL.test(contact.email)) fields["contact.email"] = "Email is required or invalid.";
  if (!PHONE.test(contact.phone)) fields["contact.phone"] = "Phone number is required or invalid.";

  const cfg = deliveryConfig();
  const rc = ruleConfig(cfg);
  const now = new Date();
  let address: Address | null = null;
  let store: PickupStore | null = null;
  let zone: Zone | null = null;
  let methodId = type === "pickup" ? "pickup" : String(f.method ?? "standard");
  let date: string | null = null;
  let slot: string | null = null;

  if (type === "delivery") {
    if (f.addressId && customer) {
      const saved = (addresses()[customer.id] ?? []).find((a) => a.id === f.addressId);
      if (!saved) fields.addressId = "Choose one of your saved addresses.";
      else address = { ...saved };
    } else {
      const a = f.address ?? {};
      if (!String(a.line1 ?? "").trim()) fields["address.line1"] = "Address is required.";
      if (!isValidPostcode(a.postcode)) fields["address.postcode"] = "Postcode must be 5 digits.";
      if (!String(a.city ?? "").trim()) fields["address.city"] = "City is required.";
      if (!String(a.state ?? "").trim()) fields["address.state"] = "Choose a state.";
      address = {
        id: "new",
        label: String(a.label ?? "Delivery address"),
        fullName: String(a.fullName || contact.fullName),
        phone: String(a.phone || contact.phone),
        line1: String(a.line1 ?? "").trim(),
        line2: String(a.line2 ?? "").trim() || undefined,
        city: String(a.city ?? "").trim(),
        state: String(a.state ?? "").trim(),
        postcode: String(a.postcode ?? "").trim(),
      };
    }
  } else {
    const pickupOn = cfg.shipping.some((x) => x.group !== "delivery" && x.enabled !== false);
    store = pickupOn ? (cfg.pickupStores.find((s) => s.id === f.storeId) ?? null) : null;
    if (!pickupOn) fail(rule("METHOD_UNAVAILABLE", "Self Pickup is not available right now."));
    if (!store) fields["pickup.storeId"] = "Choose a pick-up store.";
    if (!f.date || !pickupDates(rc, now).includes(f.date)) fields["pickup.date"] = "Choose a pick-up date.";
    if (!f.slot || !cfg.pickupSlots.includes(f.slot)) fields["pickup.slot"] = "Choose a pick-up time.";
    date = f.date ?? null;
    slot = f.slot ?? null;
  }
  if (Object.keys(fields).length) fail(invalid(fields));

  const lineKeys = (b.lineKeys?.length ? b.lineKeys : cart.lines.filter((l) => l.selected).map((l) => l.key)).filter((k) => cart.lines.some((l) => l.key === k));
  if (!lineKeys.length) fail(rule("CART_EMPTY", "Tick at least one item in your cart to check out."));

  if (type === "delivery" && address) {
    zone = zoneForPostcode(address.postcode);
    if (!zone) fail(rule("OUT_OF_AREA", `Postcode ${address.postcode} is outside our delivery area — choose Self Pick Up.`));
    address.zone = zoneView(zone);
    const m = cfg.shipping.find((x) => x.id === methodId && x.group === "delivery" && x.enabled !== false);
    if (!m || zone!.fees[methodId] == null) fail(rule("METHOD_UNAVAILABLE", `${m?.label ?? "This delivery option"} is not available for ${address.postcode}.`));
    if (methodId === "express") {
      const ex = expressStatus(zone, rc, now);
      if (!ex.ok) fail(rule("METHOD_UNAVAILABLE", `${m!.label} is not available for ${address.postcode}.`));
      date = isoDate(now);
      slot = null;
    } else if (needsDate(methodId)) {
      const slots = slotsFor(methodId, cfg);
      const mrc = ruleConfig(cfg, methodId);
      if (!f.date || dayStateWithSlots(zone!, mrc, f.date, slots, now).state !== "available") fail(rule("DATE_UNAVAILABLE", `Choose an available date for ${m!.label}.`));
      if (!f.slot || !slots.includes(f.slot) || slotStatus(zone!, mrc, f.date!, f.slot) === "full") fail(rule("SLOT_FULL", `Choose an available time slot for ${m!.label}.`));
      date = f.date!;
      slot = f.slot!;
    } else {
      date = nextAvailable(zone!, rc, now);
      if (!date) fail(rule("METHOD_UNAVAILABLE", `${m!.label} is not available for ${address.postcode}.`));
      slot = null;
    }
  } else {
    methodId = "pickup";
  }

  // stock: checked right before placing the order (prototype checkStock(), every short line listed)
  if (overrides.checkStock) {
    const short: string[] = [];
    for (const l of cart.lines.filter((x) => lineKeys.includes(x.key))) {
      const p = products().find((x) => x.id === l.productId);
      const v = p ? liveVariants(p).find((x) => x.id === l.variantId) : undefined;
      const stock = v?.stock ?? 0;
      if (!p || !v || stock < l.qty)
        short.push(`${p ? productName(p, "en").split("|")[0].trim() : "An item"}${v ? ` (${v.label})` : ""}: ${stock > 0 ? `only ${stock} left` : "now out of stock"}. Update your cart.`);
    }
    if (short.length) fail(rule("OUT_OF_STOCK", short.join(" ")));
  }

  const postcode = address?.postcode ?? null;
  const priced = priceCart(cart, { user: customer, postcode, methodId, lineKeys, usePoints: overrides.usePoints, useWallet: overrides.useWallet });
  if (!priced.result) fail(problem(503, "SERVICE_UNAVAILABLE", "PRICING_UNAVAILABLE", "We can't calculate prices right now. Please try again in a moment."));

  const handling = methodId === "special" ? (f.handling ?? []).filter((h) => cfg.special.handling.some((x) => x.id === h)) : [];
  const fulfilment: Fulfilment = {
    type,
    method: methodId,
    date,
    slot,
    address: type === "delivery" ? address : null,
    store: type === "pickup" ? store : null,
    zone: zoneView(zone),
    handling,
    note: [String(b.note ?? "").trim(), methodId === "special" ? String(f.notes ?? "").trim() : ""].filter(Boolean).join(" · "),
  };
  return { user: customer, cart, lineKeys, fulfilment, zone, methodId, postcode, priced, contact };
}

// ---------------------------------------------------------------- orders
/** Idempotency-Key → order number, so a retried "Place order" never creates a second order. */
const idempotency = defineSlice<Record<string, string>>("orderIdempotency", () => ({}));

function placedResponse(o: OrderRecord) {
  const order = orderView(o);
  const next = nextStep(order);
  return created({ order, next, payment: { next: next === "pay" ? "redirect" : "none" } }, `/v1/orders/${o.id}`);
}

export const handlers: RequestHandler[] = [
  route("checkout.validate", async ({ request }) => {
    const b = await body<CheckoutInput>(request);
    const c = checkCheckout(request, b);
    return ok({ valid: true, cart: cartView(c.cart, request), fulfilment: c.fulfilment, totals: c.priced.result!.totals, warnings: c.priced.warnings });
  }),

  route("orders.create", async ({ request }) => {
    const b = await body<OrderInput>(request);
    const key = request.headers.get("Idempotency-Key") ?? b.idempotencyKey ?? null;
    if (key && idempotency()[key]) {
      const prev = orders().find((o) => o.id === idempotency()[key]);
      if (prev) return placedResponse(prev);
    }
    const user = currentUser(request);
    if (user?.kind === "customer" && user.status === "blocked") return problem(403, "FORBIDDEN", "CUSTOMER_BLOCKED", "Ordering is paused on this account. Please contact us.");
    if (!b.consent?.pdpa) return problem(400, "VALIDATION_FAILED", "CONSENT_REQUIRED", "Please agree to the Terms and Privacy policy to place your order.", { "consent.pdpa": "Please agree to continue." });
    if (b.einvoice) {
      const e = b.einvoice;
      const fields: Record<string, string> = {};
      if (!String(e.name ?? "").trim()) fields["einvoice.name"] = "Name / company is required for the e-Invoice.";
      if (!TIN.test(String(e.tin ?? "").trim())) fields["einvoice.tin"] = "Tax ID (TIN) looks wrong (e.g. C1234567890 or IG12345678901).";
      if (!EMAIL.test(String(e.email ?? "").trim())) fields["einvoice.email"] = "E-invoice e-mail is not valid.";
      if (Object.keys(fields).length) return problem(400, "VALIDATION_FAILED", "EINVOICE_INVALID", Object.values(fields)[0], fields);
    }

    const c = checkCheckout(request, b, user?.kind === "customer" ? { usePoints: b.usePoints, useWallet: b.useWallet, checkStock: true } : { checkStock: true });
    const totals = c.priced.result!.totals;
    if (b.expectedTotal != null && Math.abs(Number(b.expectedTotal) - totals.total) > 0.009)
      return rule("PRICE_CHANGED", `Prices changed since you reviewed your order. The new total is RM${totals.total.toFixed(2)}.`);

    // payment method
    const pay = b.payment ?? {};
    const type = pay.type;
    let paymentMethod: NonNullable<Order["paymentMethod"]>;
    if (totals.total <= 0) paymentMethod = { type: type ?? "fpx" };
    else if (type === "fpx") {
      if (!pay.bank || !FPX_BANKS.includes(pay.bank)) return invalid({ "payment.bank": "Choose your bank." });
      paymentMethod = { type, bank: pay.bank };
    } else if (type === "ewallet") {
      const w = EWALLETS.find((x) => x.id === pay.wallet);
      if (!w) return invalid({ "payment.wallet": "Choose an e-wallet." });
      paymentMethod = { type, wallet: w.id };
    } else if (type === "card") {
      const card = pay.cardId && c.user ? (savedCards()[c.user.id] ?? []).find((x) => x.id === pay.cardId) : null;
      if (pay.cardId && pay.cardId !== "new" && !card) return invalid({ "payment.cardId": "That saved card is no longer available." });
      paymentMethod = { type, card: card ? `${card.brand} •••• ${card.last4}` : "new" };
    } else if (type === "cod") {
      const cod = codAllowed(totals.total, c.fulfilment.type, PRICING_DEFAULTS.codMax);
      if (!cod.ok) return rule("COD_LIMIT", c.fulfilment.type === "pickup" ? "Cash on delivery is not available for Self Pickup." : `Cash on delivery is for orders up to RM${PRICING_DEFAULTS.codMax}.`);
      paymentMethod = { type };
    } else return invalid({ "payment.type": "Choose a payment method." });

    // build the order
    const id = `DM-${nextId("dm-order", 888901)}`;
    const at = nowIso();
    const lines = c.priced.lines;
    const items: OrderItem[] = lines.map((l) => ({
      productId: l.product.id,
      name: l.product.name,
      image: l.product.images?.[0] ?? null,
      variant: l.variant.label,
      cut: l.record.cut,
      addons: l.record.addons,
      qty: l.record.qty,
      unitPrice: l.unitPrice,
      unitExtra: l.optionsExtra,
      lineTotal: l.lineTotal,
      weighed: !!l.variant.grams,
      estGrams: l.variant.grams ? l.variant.grams * l.record.qty : null,
      actualGrams: null,
      substitution: l.record.substitution ?? c.cart.substitutionDefault,
      outcome: null,
      finalTotal: null,
    }));
    const paid = totals.total <= 0;
    const paymentStatus: Order["payment"]["status"] = paid ? "paid" : paymentMethod.type === "cod" ? "cod_due" : "unpaid";
    const digits = id.replace(/\D/g, "");
    const record: OrderRecord = {
      id,
      customerId: c.user?.id ?? null,
      cartId: c.cart.id,
      paymentRef: null,
      status: paid ? "confirmed" : "ordered",
      payment: { status: paymentStatus, method: paymentLabel(paymentMethod), paidAt: paid ? at : null },
      paymentMethod,
      createdAt: at,
      items,
      totals,
      coupon: c.priced.result!.couponApplied ? c.priced.coupon?.code ?? null : null,
      fulfilment: c.fulfilment,
      contact: c.contact,
      tracking: { number: `DMX00${digits}`, carrier: "DailyMarket Fleet", driver: null, collectionCode: c.fulfilment.type === "pickup" ? String(100000 + (Number(digits) * 7919) % 900000) : null },
      canCancel: true,
      hold: totals.weightHold ?? 0,
      holdReleased: false,
      pointsToEarn: totals.pointsToEarn ?? 0,
      pointsCredited: 0,
      einvoice: b.einvoice
        ? { name: String(b.einvoice.name).trim(), tin: String(b.einvoice.tin).trim().toUpperCase(), idNo: b.einvoice.idNo?.trim() || undefined, email: String(b.einvoice.email).trim(), address: b.einvoice.address?.trim() || undefined, status: "requested", uin: null, issuedAt: null }
        : null,
      adjustments: [],
      refunds: [],
      notes: [],
      history: paid ? [{ status: "ordered", at, by: "customer" }, { status: "confirmed", at, by: "system", note: "Paid with points / wallet" }] : [{ status: "ordered", at, by: "customer" }],
      consent: { pdpa: true, marketing: !!b.consent?.marketing },
      finalTotal: null,
    };
    record.statusLabel = statusLabel(record);
    record.customerStatus = customerStatus(record);

    // side effects: stock, coupon, points, wallet, slot booking, cart
    for (const l of lines) {
      const v = products().find((p) => p.id === l.product.id)?.variants.find((x) => x.id === l.variant.id); // stock lives on the raw variant
      if (v) v.stock = Math.max(0, (v.stock ?? 0) - l.record.qty);
    }
    if (record.coupon) {
      const cp = coupons().find((x) => x.code === record.coupon);
      if (cp) cp.usage[c.user?.id ?? "guest"] = couponUses(cp, c.user) + 1;
    }
    if (c.user && totals.pointsUsed > 0) {
      (points()[c.user.id] ??= []).push({ id: `p_${digits}`, at, amount: -totals.pointsUsed, reason: `Used on ${id}`, ref: id, status: "available" });
    }
    if (c.user && totals.walletAmount > 0) {
      (wallets()[c.user.id] ??= { frozen: false, entries: [] }).entries.push({ id: `w_${digits}`, at, amount: -totals.walletAmount, reason: `Paid towards ${id}`, ref: id });
    }
    if (c.zone && c.fulfilment.date && c.fulfilment.slot && needsDate(c.methodId)) {
      const cfg = deliveryConfig();
      const k = `${c.zone.id}|${c.fulfilment.date}|${c.fulfilment.slot}`;
      cfg.booked[k] = (cfg.booked[k] ?? 0) + 1;
    }
    c.cart.lines = c.cart.lines.filter((l) => !c.lineKeys.includes(l.key));
    if (record.coupon) c.cart.coupon = null;
    c.cart.usePoints = false;
    c.cart.useWallet = false;
    c.cart.updatedAt = at;

    orders().unshift(record);
    if (key) idempotency()[key] = id;
    persist();
    return placedResponse(record);
  }),
];

