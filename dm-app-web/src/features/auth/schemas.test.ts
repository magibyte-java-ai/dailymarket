import { describe, expect, it } from "vitest";
import { destinationFor, safeNext } from "./redirect";
import { emailLoginSchema, normalizeMyMobile, otpFormSchema, phoneSchema, setPasswordSchema, toE164 } from "./schemas";

describe("normalizeMyMobile", () => {
  it.each([
    ["12-345 6789", "0123456789"],
    ["0102486720", "0102486720"],
    ["+60 11-2345 6789", "01123456789"],
    ["60123456789", "0123456789"],
  ])("%s → %s", (raw, out) => expect(normalizeMyMobile(raw)).toBe(out));

  it("rejects landlines and junk", () => {
    expect(normalizeMyMobile("03-1234 5678")).toBeNull();
    expect(normalizeMyMobile("12345")).toBeNull();
    expect(phoneSchema.safeParse({ phone: "" }).error?.issues[0].message).toBe("Mobile number is required");
  });

  it("formats E.164 for the API", () => expect(toE164("0102486720")).toBe("+60102486720"));
});

describe("otpFormSchema", () => {
  it("validates the number and keeps the code for the verify step", () => {
    const r = otpFormSchema.safeParse({ phone: "0102486720", otp: "1234" });
    expect(r.success && r.data.otp).toBe("1234");
    expect(otpFormSchema.safeParse({ phone: "03-1234 5678", otp: "" }).error?.issues[0].message).toBe("Enter a valid Malaysian mobile number");
  });
});

describe("login and password schemas", () => {
  it("uses the prototype's messages", () => {
    const r = emailLoginSchema.safeParse({ email: "john@", password: "short" });
    expect(r.error?.issues.map((i) => i.message)).toEqual(["Enter a valid email address", "Enter a valid password"]);
    expect(setPasswordSchema.safeParse({ password: "password123", confirm: "password124" }).error?.issues[0].message).toBe("Passwords do not match");
  });
});

describe("redirects", () => {
  it("only allows same-site next paths", () => {
    expect(safeNext("/checkout")).toBe("/checkout");
    expect(safeNext("//evil.example")).toBe("/");
    expect(safeNext("https://evil.example")).toBe("/");
    expect(safeNext("/login?next=/x")).toBe("/");
  });
  it("sends staff to /admin and customers to next", () => {
    expect(destinationFor({ admin: true }, "/checkout")).toBe("/admin");
    expect(destinationFor({ admin: true }, "/admin/orders")).toBe("/admin/orders");
    expect(destinationFor({ admin: false }, "/account/orders")).toBe("/account/orders");
    expect(destinationFor({ admin: false }, "/admin")).toBe("/");
  });
});
