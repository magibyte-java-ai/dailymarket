/* Login / OTP / password form schemas (messages match the prototype's login sheet). */
import { z } from "zod";

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

export const emailLoginSchema = z.object({
  email: z.string().trim().min(1, "Email is required").regex(EMAIL_RE, "Enter a valid email address"),
  password: z.string().min(1, "Password is required at least 8 characters").min(8, "Enter a valid password"),
});
export type EmailLoginValues = z.infer<typeof emailLoginSchema>;

/**
 * Malaysian mobile typed after the +60 prefix: "12-345 6789", "0123456789", "+60123456789" all work.
 * Returns the national form "0123456789", or null.
 */
export function normalizeMyMobile(raw: string): string | null {
  let s = raw.replace(/[\s-]/g, "");
  if (s.startsWith("+60")) s = "0" + s.slice(3);
  else if (s.startsWith("60")) s = "0" + s.slice(2);
  else if (s.startsWith("1")) s = "0" + s;
  return /^01\d{8,9}$/.test(s) ? s : null;
}

/** "0123456789" → "+60123456789" (E.164, what the API expects). */
export const toE164 = (national: string) => `+60${national.replace(/^0/, "")}`;

export const phoneSchema = z.object({
  phone: z
    .string()
    .trim()
    .min(1, "Mobile number is required")
    .refine((v) => normalizeMyMobile(v) !== null, "Enter a valid Malaysian mobile number"),
});
export type PhoneValues = z.infer<typeof phoneSchema>;

/**
 * Mobile login form (prototype phoneView): the number, plus the code once it was sent. The code is checked on
 * submit only after sending ("Verification code is required"); the server says whether it is right.
 */
export const otpFormSchema = phoneSchema.extend({ otp: z.string() });
export type OtpFormValues = z.infer<typeof otpFormSchema>;

export const resetRequestSchema = z.object({
  email: z.string().trim().min(1, "Email is required").regex(EMAIL_RE, "Enter a valid email address"),
});

export const setPasswordSchema = z
  .object({
    password: z.string().min(8, "Password must be at least 8 characters"),
    confirm: z.string(),
  })
  .refine((v) => v.password === v.confirm, { path: ["confirm"], message: "Passwords do not match" });
export type SetPasswordValues = z.infer<typeof setPasswordSchema>;
