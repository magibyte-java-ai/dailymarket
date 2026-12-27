/* End-to-end through the mock API: guest cart → place order (idempotent) → iPay88 start → return → tracking. */
import { afterAll, beforeAll, describe, expect, it } from "vitest";
import { setupServer } from "msw/node";
import { mockResponseSignature } from "@/features/payment/mock-signature";
import { products } from "../shared";
import { handlers as cart } from "./cart";
import { handlers as checkout } from "./checkout";
import { handlers as delivery } from "./delivery";
import { handlers as payments } from "./payments";
import { handlers as tracking } from "./tracking";

const server = setupServer(...cart, ...checkout, ...delivery, ...payments, ...tracking);
beforeAll(() => server.listen());
afterAll(() => server.close());

const origin = window.location.origin;
let cartId = "";
async function call(method: string, path: string, body?: unknown, headers: Record<string, string> = {}) {
  const res = await fetch(`${origin}/v1${path}`, {
    method,
    headers: { "Content-Type": "application/json", ...(cartId ? { "X-Cart-Id": cartId } : {}), ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const json = res.headers.get("Content-Type")?.includes("json") ? await res.json() : null;
  return { status: res.status, headers: res.headers, json };
}

const contact = { fullName: "Nur Guest", email: "guest@example.com", phone: "012-345 6789" };

describe("mock checkout flow", () => {
  const product = products().find((p) => p.category !== "ready" && p.variants.some((v) => (v.stock ?? 0) > 2))!;
  const variant = product.variants.find((v) => (v.stock ?? 0) > 2)!;

  it("gives a guest a cart id and adds items", async () => {
    const r = await call("GET", "/cart");
    expect(r.status).toBe(200);
    cartId = r.headers.get("X-Cart-Id")!;
    expect(cartId).toMatch(/^g-/);
    const add = await call("POST", "/cart/items", { productId: product.id, variantId: variant.id, qty: 2 });
    expect(add.status).toBe(201);
    expect(add.json.data.lines).toHaveLength(1);
    expect(add.json.data.totals.subtotal).toBeCloseTo(variant.price * 2, 2);
  });

  it("rejects an unknown promo code with PROMO_NOT_FOUND", async () => {
    const r = await call("POST", "/cart/promo", { code: "NOPE" });
    expect(r.status).toBe(404);
    expect(r.json.reason).toBe("PROMO_NOT_FOUND");
  });

  it("validates contact details", async () => {
    const r = await call("POST", "/checkout/validate", { fulfilment: { type: "pickup" }, contact: { fullName: "", email: "x", phone: "123" } });
    expect(r.status).toBe(400);
    expect(Object.keys(r.json.fields)).toEqual(expect.arrayContaining(["contact.fullName", "contact.email", "contact.phone", "pickup.storeId"]));
  });

  let orderId = "";
  it("places a pick-up order once per Idempotency-Key", async () => {
    const stores = await call("GET", "/pickup-stores");
    const { stores: list, dates, slots } = stores.json.data;
    const body = {
      fulfilment: { type: "pickup", storeId: list[0].id, date: dates[0], slot: slots[0] },
      contact,
      note: "",
      payment: { type: "fpx", bank: "Maybank2u" },
      consent: { pdpa: true, marketing: false },
    };
    const noConsent = await call("POST", "/orders", { ...body, consent: { pdpa: false } });
    expect(noConsent.json.reason).toBe("CONSENT_REQUIRED");
    const stockBefore = variant.stock!;
    const first = await call("POST", "/orders", body, { "Idempotency-Key": "test-key-1" });
    expect(first.status).toBe(201);
    expect(first.json.data.next).toBe("pay");
    orderId = first.json.data.order.id;
    expect(first.json.data.order.payment.status).toBe("unpaid");
    expect(first.json.data.order.tracking.collectionCode).toMatch(/^\d{6}$/);
    expect(products().find((p) => p.id === product.id)!.variants.find((v) => v.id === variant.id)!.stock).toBe(stockBefore - 2);
    const again = await call("POST", "/orders", body, { "Idempotency-Key": "test-key-1" });
    expect(again.json.data.order.id).toBe(orderId);
    const cartAfter = await call("GET", "/cart");
    expect(cartAfter.json.data.lines).toHaveLength(0);
  });

  it("starts iPay88 and records the signed result", async () => {
    const start = await call("POST", "/payments/ipay88", { orderId }, { "Idempotency-Key": "pay-1" });
    expect(start.status).toBe(200);
    const { url, formFields } = start.json.data;
    expect(url).toMatch(/^\/mock-ipay88\?/);
    expect(formFields.RefNo).toBe(orderId);
    const bad = await call("PATCH", `/orders/${orderId}/payment`, { status: "paid", signature: "forged" });
    expect(bad.json.reason).toBe("SIGNATURE_INVALID");
    const sig = mockResponseSignature(formFields.PaymentId, orderId, formFields.Amount, "1");
    const ok = await call("PATCH", `/orders/${orderId}/payment`, { status: "paid", transactionId: "T1", signature: sig, paymentId: formFields.PaymentId, amount: formFields.Amount });
    expect(ok.json.data.payment.status).toBe("paid");
    expect(ok.json.data.status).toBe("confirmed");
  });

  it("tracks the order for the guest cart and checks the contact for others", async () => {
    const own = await call("GET", `/orders/${orderId}/tracking`);
    expect(own.status).toBe(200);
    expect(own.json.data.steps[1]).toMatchObject({ id: "confirmed", done: true, current: true });
    cartId = "g-someone-else";
    const anon = await call("GET", `/orders/${orderId}/tracking?contact=wrong@example.com`);
    expect(anon.json.reason).toBe("CONTACT_MISMATCH");
    const byPhone = await call("GET", `/orders/${orderId}/tracking?contact=${encodeURIComponent("+60123456789")}`);
    expect(byPhone.status).toBe(200);
  });
});
