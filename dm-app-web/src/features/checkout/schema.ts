import { z } from "zod";
import { isPostcode } from "@/lib/format";

/*
 * One form for both checkout steps (prototype views/checkout.js). `step` decides what is validated:
 *   details → fulfilment (address or pick-up), contact, method / date / slot
 *   review  → also payment method, e-Invoice details and PDPA consent
 * Messages are English keys for t().
 */
export const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
export const TIN_RE = /^[A-Z]{1,2}\d{8,11}$/i;
export const needsDate = (method: string) => method === "scheduled" || method === "special";
/** prototype validateDetails(): digits, spaces and dashes, optional leading + */
export const PHONE_RE = /^[+\d][\d\s-]{6,}$/;
/** Delivery option names (prototype data.js shipping). */
export const METHOD_LABEL: Record<string, string> = { standard: "Normal Delivery", express: "Express Delivery", scheduled: "Scheduled Delivery", special: "Special Delivery", pickup: "Self Pickup" };

export const checkoutSchema = z
  .object({
    step: z.enum(["details", "review"]),
    fulfil: z.enum(["delivery", "pickup"]),
    addressId: z.string(),
    address: z.object({
      line1: z.string().trim(),
      line2: z.string().trim(),
      postcode: z.string().trim(),
      city: z.string().trim(),
      state: z.string().trim(),
      saveToBook: z.boolean(),
    }),
    contact: z.object({
      fullName: z.string().trim(),
      email: z.string().trim(),
      phone: z.string().trim(),
      save: z.boolean(),
    }),
    method: z.string(),
    date: z.string(),
    slot: z.string(),
    handling: z.array(z.string()),
    specialNotes: z.string().max(200, "Keep notes under 200 characters"),
    note: z.string().max(300, "Keep the note under 300 characters"),
    pickup: z.object({ storeId: z.string(), date: z.string(), slot: z.string() }),
    payment: z.object({
      type: z.enum(["fpx", "card", "ewallet", "cod"]),
      bank: z.string(),
      wallet: z.string(),
      cardId: z.string(),
    }),
    einvoiceOn: z.boolean(),
    einvoice: z.object({
      name: z.string().trim(),
      tin: z.string().trim(),
      idNo: z.string().trim(),
      email: z.string().trim(),
      address: z.string().trim(),
      save: z.boolean(),
    }),
    consent: z.boolean(),
    marketing: z.boolean(),
  })
  .superRefine((v, ctx) => {
    const err = (path: (string | number)[], message: string) => ctx.addIssue({ code: "custom", path, message });
    if (!v.contact.fullName) err(["contact", "fullName"], "Full name is required.");
    if (!EMAIL_RE.test(v.contact.email)) err(["contact", "email"], "Email is required or invalid.");
    if (!PHONE_RE.test(v.contact.phone)) err(["contact", "phone"], "Phone number is required or invalid.");
    if (v.fulfil === "pickup") {
      if (!v.pickup.storeId) err(["pickup", "storeId"], "Choose a pick-up store.");
      if (!v.pickup.date) err(["pickup", "date"], "Choose a pick-up date.");
      if (!v.pickup.slot) err(["pickup", "slot"], "Choose a pick-up time.");
    } else {
      if (!v.addressId) {
        if (!v.address.line1) err(["address", "line1"], "Address is required.");
        if (!isPostcode(v.address.postcode)) err(["address", "postcode"], "Postcode must be 5 digits.");
        if (!v.address.city) err(["address", "city"], "City is required.");
        if (!v.address.state) err(["address", "state"], "Choose a state.");
      }
      const label = METHOD_LABEL[v.method] ?? "Delivery";
      if (!v.method) err(["method"], "Choose a delivery method.");
      else if (needsDate(v.method)) {
        if (!v.date) err(["date"], `Choose an available date for ${label}.`);
        else if (!v.slot) err(["slot"], `Choose an available time slot for ${label}.`);
      }
    }
    if (v.step !== "review") return;
    if (!v.consent) err(["consent"], "Please agree to the Terms and Privacy policy to place your order.");
    if (v.payment.type === "fpx" && !v.payment.bank) err(["payment", "bank"], "Choose your bank.");
    if (v.payment.type === "ewallet" && !v.payment.wallet) err(["payment", "wallet"], "Choose an e-wallet.");
    if (v.einvoiceOn) {
      if (!v.einvoice.name) err(["einvoice", "name"], "Name / company is required for the e-Invoice.");
      if (!TIN_RE.test(v.einvoice.tin)) err(["einvoice", "tin"], "Tax ID (TIN) looks wrong (e.g. C1234567890 or IG12345678901).");
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v.einvoice.email)) err(["einvoice", "email"], "E-invoice e-mail is not valid.");
    }
  });

export type CheckoutValues = z.infer<typeof checkoutSchema>;

export const emptyCheckout = (): CheckoutValues => ({
  step: "details",
  fulfil: "delivery",
  addressId: "",
  address: { line1: "", line2: "", postcode: "", city: "", state: "Kuala Lumpur", saveToBook: false },
  contact: { fullName: "", email: "", phone: "", save: true },
  method: "standard",
  date: "",
  slot: "",
  handling: [],
  specialNotes: "",
  note: "",
  pickup: { storeId: "", date: "", slot: "" },
  payment: { type: "fpx", bank: "Maybank2u", wallet: "tng", cardId: "new" },
  einvoiceOn: false,
  einvoice: { name: "", tin: "", idNo: "", email: "", address: "", save: true },
  consent: false,
  marketing: false,
});

/** Request body for checkout.validate / orders.create from the form. */
export function toFulfilment(v: CheckoutValues) {
  if (v.fulfil === "pickup") return { type: "pickup" as const, method: "pickup", storeId: v.pickup.storeId, date: v.pickup.date, slot: v.pickup.slot };
  const base = {
    type: "delivery" as const,
    method: v.method,
    date: needsDate(v.method) ? v.date : null,
    slot: needsDate(v.method) ? v.slot : null,
    handling: v.method === "special" ? v.handling : [],
    notes: v.method === "special" ? v.specialNotes : "",
  };
  if (v.addressId) return { ...base, addressId: v.addressId };
  const { saveToBook: _s, ...address } = v.address;
  return { ...base, address: { ...address, fullName: v.contact.fullName, phone: v.contact.phone } };
}

/** Server field paths → form field names. */
export function formFieldFor(path: string): string {
  if (path === "consent.pdpa") return "consent";
  if (path === "payment.type") return "payment.type";
  return path;
}
