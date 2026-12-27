import { describe, expect, it } from "vitest";
import { checkoutSchema, emptyCheckout, toFulfilment, type CheckoutValues } from "./schema";

const filled = (patch: (v: CheckoutValues) => void = () => {}) => {
  const v = emptyCheckout();
  v.contact = { fullName: "John Daily", email: "dailymart@gmail.com", phone: "010-248 6720", save: true };
  v.address = { line1: "D10, Daily Residences", line2: "", postcode: "50480", city: "Kuala Lumpur", state: "Kuala Lumpur", saveToBook: false };
  patch(v);
  return v;
};
const issues = (v: CheckoutValues) => {
  const r = checkoutSchema.safeParse(v);
  return r.success ? [] : r.error.issues.map((i) => i.path.join("."));
};

describe("checkout schema", () => {
  it("accepts a complete delivery step", () => {
    expect(issues(filled())).toEqual([]);
  });

  it("validates the postcode and phone number like the prototype", () => {
    expect(issues(filled((v) => { v.address.postcode = "5048"; v.contact.phone = "123"; }))).toEqual(["contact.phone", "address.postcode"]);
    expect(issues(filled((v) => { v.contact.phone = "+60 3-1234 5678"; }))).toEqual([]);
  });

  it("names the method in date / slot messages", () => {
    const r = checkoutSchema.safeParse(filled((v) => { v.method = "scheduled"; }));
    expect(r.success ? "" : r.error.issues[0].message).toBe("Choose an available date for Scheduled Delivery.");
  });

  it("skips the typed address when a saved one is chosen", () => {
    expect(issues(filled((v) => { v.addressId = "home"; v.address.line1 = ""; v.address.postcode = ""; }))).toEqual([]);
  });

  it("needs a date and slot for scheduled delivery", () => {
    expect(issues(filled((v) => { v.method = "scheduled"; }))).toEqual(["date"]);
    expect(issues(filled((v) => { v.method = "special"; v.date = "2026-12-01"; }))).toEqual(["slot"]);
  });

  it("needs store, date and time for pick-up", () => {
    expect(issues(filled((v) => { v.fulfil = "pickup"; }))).toEqual(["pickup.storeId", "pickup.date", "pickup.slot"]);
  });

  it("requires PDPA consent and a valid e-Invoice on the review step", () => {
    expect(issues(filled((v) => { v.step = "review"; }))).toEqual(["consent"]);
    expect(issues(filled((v) => { v.step = "review"; v.consent = true; v.einvoiceOn = true; v.einvoice.tin = "123"; }))).toEqual(["einvoice.name", "einvoice.tin", "einvoice.email"]);
    expect(issues(filled((v) => { v.step = "review"; v.consent = true; v.einvoiceOn = true; v.einvoice = { name: "Daily Sdn Bhd", tin: "C1234567890", idNo: "", email: "a@b.my", address: "", save: true }; }))).toEqual([]);
  });

  it("builds the fulfilment body", () => {
    expect(toFulfilment(filled((v) => { v.addressId = "home"; }))).toMatchObject({ type: "delivery", method: "standard", addressId: "home", date: null });
    expect(toFulfilment(filled((v) => { v.fulfil = "pickup"; v.pickup = { storeId: "mont-kiara", date: "2026-12-01", slot: "10am – 12pm" }; }))).toEqual({ type: "pickup", method: "pickup", storeId: "mont-kiara", date: "2026-12-01", slot: "10am – 12pm" });
  });
});
