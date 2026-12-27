import { describe, expect, it } from "vitest";
import { addressSchema, claimSchema, einvoiceSchema, profileSchema, referralCodeSchema } from "./schemas";

const address = { label: "My Home", fullName: "John Daily", phone: "012-345 6789", line1: "D10, Daily Residences", line2: "", city: "Kuala Lumpur", state: "Kuala Lumpur", postcode: "50480", preferred: true };
const issues = (r: { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } }) =>
  Object.fromEntries((r.error?.issues ?? []).map((i) => [i.path.join("."), i.message]));

describe("addressSchema", () => {
  it("accepts a Malaysian address", () => {
    expect(addressSchema.safeParse(address).success).toBe(true);
    expect(addressSchema.safeParse({ ...address, phone: "+60102486720" }).success).toBe(true);
  });

  it("checks the postcode, mobile and state like the backend", () => {
    const r = addressSchema.safeParse({ ...address, postcode: "5048", phone: "0312345678", state: "Bangkok" });
    expect(issues(r)).toEqual({
      postcode: "Postcode should be 5 digits",
      phone: "Enter a valid Malaysian mobile number",
      state: "Choose a Malaysian state",
    });
  });

  it("requires the main fields", () => {
    const r = addressSchema.safeParse({ ...address, label: " ", line1: "", city: "" });
    expect(Object.keys(issues(r)).sort()).toEqual(["city", "label", "line1"]);
  });
});

describe("profileSchema", () => {
  it("allows an empty e-mail / phone but validates filled ones", () => {
    expect(profileSchema.safeParse({ name: "Aina", email: "", phone: "", lang: "ms" }).success).toBe(true);
    expect(issues(profileSchema.safeParse({ name: "", email: "x@", phone: "123", lang: "en" }))).toEqual({
      name: "Full name is required",
      email: "Enter a valid email address",
      phone: "Enter a valid Malaysian mobile number",
    });
  });
});

describe("einvoiceSchema", () => {
  it("upper-cases and checks the LHDN TIN", () => {
    const ok = einvoiceSchema.safeParse({ name: "John", tin: "ig12345678090", email: "j@x.my" });
    expect(ok.success && ok.data.tin).toBe("IG12345678090");
    expect(einvoiceSchema.safeParse({ name: "John", tin: "12345", email: "j@x.my" }).success).toBe(false);
  });
});

describe("claimSchema", () => {
  const item = (o: Partial<{ index: number; picked: boolean; qty: number; max: number; reason: string }>) => ({ index: 0, picked: false, qty: 1, max: 2, reason: "Not fresh / spoiled", ...o });
  it("needs at least one picked item", () => {
    const r = claimSchema.safeParse({ items: [item({})], resolution: "wallet" });
    expect(issues(r)).toEqual({ items: "Choose at least one item and a reason." });
  });
  it("limits the quantity to what is left and checks the reason", () => {
    const r = claimSchema.safeParse({ items: [item({ picked: true, qty: 3 }), item({ index: 1, picked: true, reason: "Bored" })], resolution: "original" });
    expect(issues(r)).toEqual({ "items.0.qty": "Choose 1 to 2", "items.1.reason": "Choose a reason" });
  });
  it("accepts a valid report", () => {
    expect(claimSchema.safeParse({ items: [item({ picked: true, qty: 2 })], note: "Smelled off", resolution: "replace" }).success).toBe(true);
  });
});

describe("referralCodeSchema", () => {
  it("upper-cases codes", () => {
    const r = referralCodeSchema.safeParse({ code: " aina10 " });
    expect(r.success && r.data.code).toBe("AINA10");
    expect(referralCodeSchema.safeParse({ code: "a!" }).success).toBe(false);
    expect(referralCodeSchema.safeParse({ code: "ab12" }).success).toBe(false); // prototype: 6 to 16 letters / digits
  });
});
