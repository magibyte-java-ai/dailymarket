/* Mock handlers: payments.methods, payments.start, payments.update (mock iPay88). */
import type { RequestHandler } from "msw";
import type { Order, PaymentType } from "@/api/types";
import { MOCK_MERCHANT_CODE, mockRequestSignature, mockResponseSignature } from "@/features/payment/mock-signature";
import { defineSlice, nowIso, persist } from "../db";
import { body, cartKey, conflict, currentUser, invalid, notFound, ok, problem, query, route, rule } from "../http";
import { orders, type OrderRecord } from "../shared";
import { codAllowed, PRICING_DEFAULTS } from "./pricing-rules";
import { orderView } from "./order-view";

/** The prototype's bank list (commerce-ext.js BANKS). */
export const FPX_BANKS = ["Maybank2u", "CIMB Clicks", "Public Bank", "RHB Now", "Hong Leong Connect", "AmOnline", "Bank Islam", "BSN"];
export const EWALLETS = [
  { id: "tng", label: "Touch 'n Go eWallet" },
  { id: "grabpay", label: "GrabPay" },
  { id: "shopeepay", label: "ShopeePay" },
  { id: "boost", label: "Boost" },
];
export const CARD_BRANDS = ["Visa", "Mastercard", "Amex"];

/** iPay88 PaymentId per method (approximate codes; the real list comes from the iPay88 merchant account). */
function paymentId(pm: NonNullable<Order["paymentMethod"]>): string {
  if (pm.type === "card") return "2";
  if (pm.type === "ewallet") return ({ tng: "538", grabpay: "523", shopeepay: "801", boost: "210" } as Record<string, string>)[pm.wallet ?? ""] ?? "538";
  const i = FPX_BANKS.indexOf(pm.bank ?? "");
  return String(i >= 0 ? 6 + i : 6);
}

export function paymentLabel(pm: NonNullable<Order["paymentMethod"]>): string {
  if (pm.type === "cod") return "Cash on delivery";
  if (pm.type === "card") return `iPay88 · Credit / Debit Card${pm.card && pm.card !== "new" ? ` (${pm.card})` : ""}`;
  if (pm.type === "ewallet") return `iPay88 · ${EWALLETS.find((w) => w.id === pm.wallet)?.label ?? "e-wallet"}`;
  return `iPay88 · Online Banking (FPX)${pm.bank ? ` · ${pm.bank}` : ""}`;
}

export interface SavedCard {
  id: string;
  brand: string;
  last4: string;
  exp: string;
}
/** Cards saved with iPay88 tokenisation, per customer. */
export const savedCards = defineSlice<Record<string, SavedCard[]>>("paymentSavedCards", () => ({
  usr_1001: [
    { id: "card_1", brand: "Visa", last4: "4242", exp: "08/28" },
  ],
}));

/** The open iPay88 attempt per order (PaymentId + amount the signature covers). */
const attempts = defineSlice<Record<string, { paymentId: string; amount: string; startedAt: string }>>("paymentAttempts", () => ({}));

/** The order if this shopper may pay / see it: its customer, or the guest cart that placed it. */
export function ownedOrder(request: Request, id: string): OrderRecord | null {
  const o = orders().find((x) => x.id.toUpperCase() === id.toUpperCase());
  if (!o) return null;
  const user = currentUser(request);
  if (user?.kind === "customer" && o.customerId === user.id) return o;
  if (!o.customerId && o.cartId && o.cartId === cartKey(request)) return o;
  if (!o.customerId && o.cartId && request.headers.get("X-Cart-Id") === o.cartId) return o;
  return null;
}

const amountText = (n: number) => n.toFixed(2);

export const handlers: RequestHandler[] = [
  route("payments.methods", ({ request }) => {
    const q = query(request);
    const total = Number(q.get("total") ?? 0) || 0;
    const fulfilment = q.get("fulfilment") === "pickup" ? "pickup" : "delivery";
    const user = currentUser(request);
    const cod = codAllowed(total, fulfilment, PRICING_DEFAULTS.codMax);
    return ok({
      fpxBanks: FPX_BANKS,
      cards: user?.kind === "customer" ? (savedCards()[user.id] ?? []) : [],
      cardBrands: CARD_BRANDS,
      eWallets: EWALLETS,
      cod: { available: cod.ok, max: PRICING_DEFAULTS.codMax, reason: cod.reason ?? null },
      gateway: "iPay88",
    });
  }),

  route("payments.start", async ({ request }) => {
    const b = await body<{ orderId?: string; method?: PaymentType; bank?: string; wallet?: string; cardId?: string }>(request);
    const o = b.orderId ? ownedOrder(request, b.orderId) : null;
    if (!o) return notFound("order", b.orderId);
    if (o.status === "canceled") return conflict("ORDER_CANCELED", `Order ${o.id} was canceled.`);
    if (o.payment.status === "paid") return conflict("ALREADY_PAID", `Order ${o.id} is already paid.`);

    // optional change of method (retry with another method)
    if (b.method) {
      const pm: NonNullable<Order["paymentMethod"]> = { type: b.method };
      if (b.method === "fpx") {
        if (!b.bank || !FPX_BANKS.includes(b.bank)) return invalid({ bank: "Choose your bank." });
        pm.bank = b.bank;
      } else if (b.method === "ewallet") {
        if (!EWALLETS.some((w) => w.id === b.wallet)) return invalid({ wallet: "Choose an e-wallet." });
        pm.wallet = b.wallet;
      } else if (b.method === "card") {
        const user = currentUser(request);
        const card = b.cardId && user ? (savedCards()[user.id] ?? []).find((c) => c.id === b.cardId) : null;
        pm.card = card ? `${card.brand} •••• ${card.last4}` : "new";
      } else if (b.method !== "cod") return invalid({ method: "Choose a payment method." });
      o.paymentMethod = pm;
      o.payment.method = paymentLabel(pm);
    }
    const pm = o.paymentMethod ?? { type: "fpx", bank: "Maybank2u" };

    if (pm.type === "cod") {
      const cod = codAllowed(o.totals.total, o.fulfilment.type);
      if (!cod.ok) return rule("COD_LIMIT", `Cash on delivery is for delivery orders up to RM${PRICING_DEFAULTS.codMax}.`);
      o.payment.status = "cod_due";
      persist();
      return ok({ status: "cod_due", orderId: o.id, order: orderView(o) });
    }

    const amount = amountText(o.totals.total);
    const pid = paymentId(pm);
    attempts()[o.id] = { paymentId: pid, amount, startedAt: nowIso() };
    o.payment.status = "pending";
    persist();
    const origin = new URL(request.url).origin;
    const formFields: Record<string, string> = {
      MerchantCode: MOCK_MERCHANT_CODE,
      PaymentId: pid,
      RefNo: o.id,
      Amount: amount,
      Currency: "MYR",
      ProdDesc: `DailyMarket order ${o.id} (${o.items.length} item${o.items.length === 1 ? "" : "s"})`,
      UserName: o.contact.fullName,
      UserEmail: o.contact.email,
      UserContact: o.contact.phone,
      Remark: "",
      Lang: "UTF-8",
      SignatureType: "SHA256",
      Signature: mockRequestSignature(o.id, amount),
      ResponseURL: `${origin}/payment/return`,
      BackendURL: `${origin}/v1/payments/ipay88/backend`,
      // mock-only hints so the fake gateway can draw the right screen
      xMethod: pm.type,
      ...(pm.bank ? { xBank: pm.bank } : {}),
      ...(pm.wallet ? { xWallet: pm.wallet } : {}),
      ...(pm.card ? { xCard: pm.card } : {}),
    };
    return ok({ url: `/mock-ipay88?${new URLSearchParams(formFields).toString()}`, formFields, method: "GET" });
  }),

  route("payments.update", async ({ request, params }) => {
    const o = ownedOrder(request, String(params.id));
    if (!o) return notFound("order", params.id);
    const b = await body<{ status?: string; transactionId?: string; signature?: string; paymentId?: string; amount?: string; errDesc?: string }>(request);
    const success = b.status === "paid" || b.status === "1";
    if (o.payment.status === "paid") return ok({ orderId: o.id, payment: o.payment, status: o.status, order: orderView(o) });

    const attempt = attempts()[o.id];
    if (!attempt) return conflict("NO_PAYMENT_ATTEMPT", "No payment was started for this order. Please try again.");
    const expected = mockResponseSignature(b.paymentId ?? attempt.paymentId, o.id, attempt.amount, success ? "1" : "0");
    if (b.signature !== expected) return problem(400, "VALIDATION_FAILED", "SIGNATURE_INVALID", "We couldn't verify the payment response. If you were charged, contact us with your order number.");
    if (b.amount && b.amount !== attempt.amount) return problem(400, "VALIDATION_FAILED", "AMOUNT_MISMATCH", "The paid amount doesn't match your order.");

    const at = nowIso();
    if (success) {
      o.payment = { ...o.payment, status: "paid", paidAt: at };
      o.paymentRef = b.transactionId ?? null;
      if (o.status === "ordered") {
        o.status = "confirmed";
        (o.history ??= []).push({ status: "confirmed", at, by: "system", note: `Paid via ${o.payment.method}${b.transactionId ? ` (${b.transactionId})` : ""}` });
      }
      delete attempts()[o.id];
    } else {
      o.payment = { ...o.payment, status: "failed" };
    }
    persist();
    return ok({ orderId: o.id, payment: o.payment, status: o.status, message: success ? "Payment received." : b.errDesc || "Payment was not completed.", order: orderView(o) });
  }),
];
