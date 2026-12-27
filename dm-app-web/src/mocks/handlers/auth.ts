/* Mock handlers: auth.* (login, social, OTP, logout, password reset/set, refresh).
 * Demo: dailymart@gmail.com / password123, or OTP to 0102486720 with code 1234. Staff log in here too (session.admin). */
import type { RequestHandler } from "msw";
import { defineSlice, nextId, nowIso, persist } from "../db";
import { body, invalid, noContent, ok, problem, route } from "../http";
import { issueSession, sessions, users, type MockUser } from "../shared";

export const OTP_DEMO_CODE = "1234";
const OTP_RESEND_SECONDS = 30;
const OTP_TTL_SECONDS = 300;
const RESET_TTL_MS = 60 * 60e3;
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

/** "+60 12-345 6789" / "60123456789" / "123456789" → "0123456789"; null if not a Malaysian mobile. */
export function normalizeMyPhone(raw: unknown): string | null {
  let s = String(raw ?? "").replace(/[\s-]/g, "");
  if (s.startsWith("+60")) s = "0" + s.slice(3);
  else if (s.startsWith("60")) s = "0" + s.slice(2);
  else if (s.startsWith("1")) s = "0" + s;
  return /^01\d{8,9}$/.test(s) ? s : null;
}

interface OtpRecord {
  code: string;
  sentAt: string;
  expiresAt: string;
  attempts: number;
}
const otpCodes = defineSlice<Record<string, OtpRecord>>("otpCodes", () => ({}));

interface ResetRecord {
  token: string;
  userId: string;
  expiresAt: string;
}
const passwordResets = defineSlice<ResetRecord[]>("passwordResets", () => []);

const findByEmail = (email: string) => users().find((u) => u.email.toLowerCase() === email.toLowerCase() && u.status !== "deleted");
const findByPhone = (phone: string) => users().find((u) => u.kind === "customer" && normalizeMyPhone(u.phone) === phone && u.status !== "deleted");

/** Creates a customer account (sign-up through e-mail, OTP or a social provider). */
export function createCustomer(init: { name: string; email?: string; phone?: string; password?: string }): MockUser {
  const u: MockUser = {
    id: `usr_${nextId("user", 2001)}`,
    kind: "customer",
    name: init.name,
    email: init.email ?? "",
    phone: init.phone ?? "",
    lang: "en",
    password: init.password,
    status: "active",
    createdAt: nowIso(),
  };
  users().push(u);
  persist();
  return u;
}

const blocked = () => problem(403, "FORBIDDEN", "ACCOUNT_BLOCKED", "This account is blocked. Please contact DailyMarket.");

function decodeMockSocialCode(provider: string, code: string): { email: string; name: string } | null {
  // mock mode: the consent dialog returns "mock:<provider>:<email>:<name>" (URI-encoded parts)
  const [tag, p, email, name] = code.split(":");
  if (tag !== "mock" || p !== provider || !email) return null;
  const e = decodeURIComponent(email);
  return EMAIL_RE.test(e) ? { email: e, name: decodeURIComponent(name ?? "") || e.split("@")[0] } : null;
}

export const handlers: RequestHandler[] = [
  route("auth.login", async ({ request }) => {
    const b = await body<{ email?: string; password?: string }>(request);
    const email = String(b.email ?? "").trim();
    const password = String(b.password ?? "");
    const fields: Record<string, string> = {};
    if (!email) fields.email = "Email is required";
    else if (!EMAIL_RE.test(email)) fields.email = "Enter a valid email address";
    if (!password) fields.password = "Password is required";
    if (Object.keys(fields).length) return invalid(fields);

    const u = findByEmail(email);
    if (!u) {
      // "Log in or sign up": a new e-mail creates a customer account (like the prototype)
      if (password.length < 8) return invalid({ password: "Password must be at least 8 characters" });
      const created = createCustomer({ name: email.split("@")[0], email, password });
      persist();
      return ok({ ...issueSession(created), isNewUser: true });
    }
    if (u.password !== password) return problem(401, "UNAUTHENTICATED", "INVALID_CREDENTIALS", "Enter a valid password", { password: "Enter a valid password" });
    if (u.status === "blocked") return blocked();
    const session = issueSession(u);
    persist();
    return ok({ ...session, isNewUser: false });
  }),

  route("auth.social", async ({ request, params }) => {
    const provider = String(params.provider);
    if (!["google", "github"].includes(provider)) return problem(404, "NOT_FOUND", "NOT_FOUND", `Sign-in with ${provider} isn't available`);
    const b = await body<{ code?: string; idToken?: string; redirectUri?: string }>(request);
    const code = String(b.code ?? b.idToken ?? "");
    if (!code) return invalid({ code: "Missing authorization code" });
    const profile = decodeMockSocialCode(provider, code);
    if (!profile) return problem(401, "UNAUTHENTICATED", "SOCIAL_FAILED", `We couldn't sign you in with ${provider === "github" ? "GitHub" : "Google"}. Please try again.`);
    let u = findByEmail(profile.email);
    const isNewUser = !u;
    if (u && u.kind !== "customer") return problem(403, "FORBIDDEN", "FORBIDDEN", "Staff accounts log in with e-mail and password");
    if (u?.status === "blocked") return blocked();
    u ??= createCustomer({ name: profile.name, email: profile.email });
    const session = issueSession(u);
    persist();
    return ok({ ...session, isNewUser });
  }),

  route("auth.otpRequest", async ({ request }) => {
    const b = await body<{ phone?: string }>(request);
    const phone = normalizeMyPhone(b.phone);
    if (!phone) return invalid({ phone: "Enter a valid Malaysian mobile number" });
    const prev = otpCodes()[phone];
    if (prev && Date.now() - new Date(prev.sentAt).getTime() < OTP_RESEND_SECONDS * 1000) {
      return problem(429, "RATE_LIMITED", "RATE_LIMITED", "Please wait a moment before asking for another code.");
    }
    otpCodes()[phone] = { code: OTP_DEMO_CODE, sentAt: nowIso(), expiresAt: new Date(Date.now() + OTP_TTL_SECONDS * 1000).toISOString(), attempts: 0 };
    persist();
    return ok({ sent: true, resendAfterSeconds: OTP_RESEND_SECONDS, expiresInSeconds: OTP_TTL_SECONDS, codeLength: OTP_DEMO_CODE.length });
  }),

  route("auth.otpVerify", async ({ request }) => {
    const b = await body<{ phone?: string; code?: string; name?: string }>(request);
    const phone = normalizeMyPhone(b.phone);
    const code = String(b.code ?? "").trim();
    if (!phone) return invalid({ phone: "Enter a valid Malaysian mobile number" });
    if (!/^\d{4,6}$/.test(code)) return invalid({ code: "Verification code is required" });
    const rec = otpCodes()[phone];
    if (!rec || new Date(rec.expiresAt).getTime() < Date.now()) {
      return problem(410, "GONE", "OTP_EXPIRED", "This code has expired. Ask for a new one.", { code: "This code has expired. Ask for a new one." });
    }
    rec.attempts += 1;
    if (rec.attempts > 5) {
      delete otpCodes()[phone];
      persist();
      return problem(429, "RATE_LIMITED", "RATE_LIMITED", "Too many wrong codes. Ask for a new one.");
    }
    if (rec.code !== code) {
      persist();
      return problem(400, "VALIDATION_FAILED", "OTP_INVALID", "Your verification code is incorrect", { code: "Your verification code is incorrect" });
    }
    delete otpCodes()[phone];
    let u = findByPhone(phone);
    const isNewUser = !u;
    if (u?.status === "blocked") return blocked();
    u ??= createCustomer({ name: String(b.name ?? "").trim(), phone });
    const session = issueSession(u);
    persist();
    return ok({ ...session, isNewUser });
  }),

  route("auth.logout", async ({ request }) => {
    const token = request.headers.get("Authorization")?.replace(/^Bearer /, "");
    const b = await body<{ refreshToken?: string }>(request);
    const all = sessions();
    for (let i = all.length - 1; i >= 0; i--) {
      if ((token && all[i].token === token) || (b.refreshToken && all[i].refreshToken === b.refreshToken)) all.splice(i, 1);
    }
    persist();
    return noContent();
  }),

  route("auth.refresh", async ({ request }) => {
    const b = await body<{ refreshToken?: string }>(request);
    const all = sessions();
    const i = all.findIndex((s) => s.refreshToken === b.refreshToken);
    const u = i >= 0 ? users().find((x) => x.id === all[i].userId) : undefined;
    if (i < 0 || !u || u.status !== "active") return problem(401, "UNAUTHENTICATED", "REFRESH_INVALID", "Please log in again");
    all.splice(i, 1); // rotate: the old refresh token can't be used twice
    const session = issueSession(u);
    persist();
    return ok(session);
  }),

  route("auth.passwordReset", async ({ request }) => {
    const b = await body<{ email?: string }>(request);
    const email = String(b.email ?? "").trim();
    if (!EMAIL_RE.test(email)) return invalid({ email: email ? "Enter a valid email address" : "Email is required" });
    const u = findByEmail(email);
    let demoResetUrl: string | undefined;
    if (u) {
      const token = `rst_${crypto.randomUUID()}`;
      passwordResets().push({ token, userId: u.id, expiresAt: new Date(Date.now() + RESET_TTL_MS).toISOString() });
      persist();
      demoResetUrl = `/reset-password?token=${token}`;
    }
    // same answer whether or not the e-mail exists (no account enumeration); the link is a mock-mode convenience
    return ok({ sent: true, ...(demoResetUrl ? { demoResetUrl } : {}) }, { status: 202 });
  }),

  route("auth.passwordSet", async ({ request }) => {
    const b = await body<{ resetToken?: string; password?: string }>(request);
    const password = String(b.password ?? "");
    if (password.length < 8) return invalid({ password: "Password must be at least 8 characters" });
    const list = passwordResets();
    const i = list.findIndex((r) => r.token === b.resetToken);
    if (i < 0 || new Date(list[i].expiresAt).getTime() < Date.now()) {
      if (i >= 0) list.splice(i, 1);
      persist();
      return problem(410, "GONE", "TOKEN_EXPIRED", "This reset link has expired or was already used. Ask for a new one.");
    }
    const u = users().find((x) => x.id === list[i].userId);
    list.splice(i, 1);
    if (!u) return problem(410, "GONE", "TOKEN_EXPIRED", "This reset link has expired or was already used. Ask for a new one.");
    u.password = password;
    // log out everywhere after a reset
    const all = sessions();
    for (let k = all.length - 1; k >= 0; k--) if (all[k].userId === u.id) all.splice(k, 1);
    persist();
    return ok({ updated: true });
  }),
];
