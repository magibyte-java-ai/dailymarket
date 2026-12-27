/* Form schemas for My Account (validate like the backend: Malaysian postcode, mobile and state). */
import { z } from "zod";
import { isMyPhone, isPostcode } from "@/lib/format";

export const MY_STATES = [
  "Kuala Lumpur", "Selangor", "Putrajaya", "Negeri Sembilan", "Melaka", "Johor", "Pahang", "Perak",
  "Penang", "Kedah", "Perlis", "Kelantan", "Terengganu", "Sabah", "Sarawak", "Labuan",
] as const;

const required = (msg = "Required") => z.string().trim().min(1, msg);
const myPhone = required().refine(isMyPhone, "Enter a valid Malaysian mobile number");

export const addressSchema = z.object({
  label: required().max(40, "Keep the label under 40 characters"),
  fullName: required(),
  phone: myPhone,
  line1: required(),
  line2: z.string().trim().optional().default(""),
  city: required(),
  state: z.enum(MY_STATES, { error: "Choose a Malaysian state" }),
  postcode: required().refine(isPostcode, "Postcode should be 5 digits"),
  preferred: z.boolean().default(false),
});
export type AddressFormValues = z.input<typeof addressSchema>;
export type AddressFormOutput = z.output<typeof addressSchema>;

export const profileSchema = z.object({
  name: required("Full name is required"),
  email: z.string().trim().email("Enter a valid email address").or(z.literal("")),
  phone: z.string().trim().refine((v) => v === "" || isMyPhone(v), "Enter a valid Malaysian mobile number"),
  lang: z.enum(["en", "zh", "ms"]),
});
export type ProfileFormValues = z.infer<typeof profileSchema>;

/* My Details edit pages (prototype account.js submitEdit): one field each. */
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
export const editNameSchema = z.object({ value: z.string().trim().refine((v) => v.length > 0, "Full name is required") });
export const editEmailSchema = z.object({ value: z.string().trim().refine((v) => EMAIL_RE.test(v), "Enter a valid email address") });
export const editPhoneSchema = z.object({ value: z.string().trim().refine(isMyPhone, "Enter a valid Malaysian mobile number") });

export const passwordChangeSchema = z
  .object({
    currentPassword: z.string(),
    password: z.string().min(8, "Password must be at least 8 characters"),
    confirm: z.string(),
  })
  .refine((v) => v.password === v.confirm, { path: ["confirm"], message: "Passwords do not match" });
export type PasswordChangeValues = z.infer<typeof passwordChangeSchema>;

/** LHDN taxpayer identification number: IG (individual) or a company/other prefix + digits. */
export const TIN_RE = /^(IG|C|D|E|F|FA|PT|TA|TC|TN|TR|TP|J|LE)\d{8,13}$/;
export const einvoiceSchema = z.object({
  name: required(),
  tin: z
    .string()
    .trim()
    .transform((v) => v.toUpperCase())
    .refine((v) => TIN_RE.test(v), "Enter your LHDN TIN, e.g. IG12345678090 or C1234567890"),
  idNo: z.string().trim().optional().default(""),
  email: z.string().trim().email("Enter a valid email address"),
  address: z.string().trim().optional().default(""),
});
export type EInvoiceFormValues = z.input<typeof einvoiceSchema>;

export const CLAIM_REASONS = ["Not fresh / spoiled", "Damaged or leaking", "Missing item", "Wrong item or cut", "Weight much lower than ordered", "Other"] as const;

export const claimSchema = z.object({
  items: z
    .array(z.object({ index: z.number().int().min(0), picked: z.boolean(), qty: z.number().int().min(1), max: z.number().int().min(0), reason: z.string() }))
    .superRefine((items, ctx) => {
      if (!items.some((i) => i.picked)) ctx.addIssue({ code: "custom", message: "Choose at least one item and a reason.", path: [] });
      items.forEach((i, k) => {
        if (!i.picked) return;
        if (i.qty > i.max) ctx.addIssue({ code: "custom", message: `Choose 1 to ${i.max}`, path: [k, "qty"] });
        if (!(CLAIM_REASONS as readonly string[]).includes(i.reason)) ctx.addIssue({ code: "custom", message: "Choose a reason", path: [k, "reason"] });
      });
    }),
  note: z.string().trim().max(1000, "Keep it under 1000 characters").optional().default(""),
  resolution: z.enum(["wallet", "original", "replace"]),
});
export type ClaimFormValues = z.input<typeof claimSchema>;

export const inviteSchema = z.object({
  to: z
    .string()
    .trim()
    .refine((v) => /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(v) || isMyPhone(v), "Enter your friend's e-mail or Malaysian mobile number"),
});

export const referralCodeSchema = z.object({
  code: z
    .string()
    .trim()
    .transform((v) => v.toUpperCase())
    .refine((v) => /^[A-Z0-9]{6,16}$/.test(v), "That referral code is not valid."),
});
