/* Mock handlers: account.* (profile, addresses, consents, cookie choice, e-Invoice profile, saved cards, data export,
 * delete account). The address book lives in shared-commerce (addresses); profile extras live here (profiles). */
import type { RequestHandler } from "msw";
import type { Address, Lang } from "@/api/types";
import { defineSlice, nowIso, persist } from "../db";
import { body, conflict, currentUser, invalid, noContent, notFound, ok, problem, requireCustomer, route } from "../http";
import { orders, publicUser, sessions, users, type MockUser } from "../shared";
import { addresses, points, wallets, zoneForPostcode } from "../shared-commerce";
import { normalizeMyPhone } from "./auth";
import { notifications, notificationPrefs, prefsFor } from "./notifications";

export const MY_STATES = [
  "Kuala Lumpur", "Selangor", "Putrajaya", "Negeri Sembilan", "Melaka", "Johor", "Pahang", "Perak",
  "Penang", "Kedah", "Perlis", "Kelantan", "Terengganu", "Sabah", "Sarawak", "Labuan",
];
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;

export interface EInvoiceProfile {
  name: string;
  tin: string;
  idNo?: string;
  email: string;
  address?: string;
}
export interface SavedCard {
  id: string;
  brand: string;
  last4: string;
  exp: string;
  default?: boolean;
}
interface Profile {
  consents: { pdpa: boolean; marketing: boolean; at: string };
  cookies: { essential: true; analytics: boolean; marketing: boolean; at: string } | null;
  einvoice: EInvoiceProfile | null;
  cards: SavedCard[];
  exportRequest: { requestedAt: string; readyAt: string } | null;
}

const newProfile = (): Profile => ({ consents: { pdpa: true, marketing: false, at: nowIso() }, cookies: null, einvoice: null, cards: [], exportRequest: null });

export const profiles = defineSlice<Record<string, Profile>>("profiles", () => ({
  usr_1001: {
    consents: { pdpa: true, marketing: true, at: "2026-01-12T09:00:00+08:00" },
    cookies: null,
    einvoice: null,
    cards: [
      { id: "card_1", brand: "Visa", last4: "4242", exp: "08/28", default: true },
      { id: "card_2", brand: "Mastercard", last4: "5454", exp: "02/27" },
    ],
    exportRequest: null,
  },
}));

export function profileOf(userId: string): Profile {
  const all = profiles();
  all[userId] ??= newProfile();
  return all[userId];
}

const zoneView = (postcode: string) => {
  const z = zoneForPostcode(postcode);
  return z ? { id: z.id, name: z.name } : null;
};
export const addressView = (a: Address): Address => ({ ...a, zone: zoneView(a.postcode) });
export const addressBook = (userId: string): Address[] => (addresses()[userId] ?? []).map(addressView);

function meView(u: MockUser) {
  const p = profileOf(u.id);
  const preferred = (addresses()[u.id] ?? []).find((a) => a.preferred);
  return {
    ...publicUser(u),
    preferredAddressId: preferred?.id ?? null,
    hasPassword: !!u.password,
    consents: p.consents,
    einvoiceProfile: p.einvoice,
    notificationPrefs: prefsFor(u.id),
  };
}

function validateAddress(b: Record<string, unknown>): { value: Omit<Address, "id" | "zone">; fields: Record<string, string> } {
  const s = (k: string) => String(b[k] ?? "").trim();
  const value = {
    label: s("label"), fullName: s("fullName"), phone: s("phone"), line1: s("line1"), line2: s("line2"),
    city: s("city"), state: s("state"), postcode: s("postcode"), preferred: b.preferred === true,
  };
  const fields: Record<string, string> = {};
  for (const k of ["label", "fullName", "phone", "line1", "city", "state", "postcode"] as const) if (!value[k]) fields[k] = "Required";
  if (value.label.length > 40) fields.label = "Keep the label under 40 characters";
  if (value.postcode && !/^\d{5}$/.test(value.postcode)) fields.postcode = "Postcode should be 5 digits";
  if (value.phone && !normalizeMyPhone(value.phone)) fields.phone = "Enter a valid Malaysian mobile number";
  if (value.state && !MY_STATES.includes(value.state)) fields.state = "Choose a Malaysian state";
  return { value, fields };
}

const slug = (s: string) => s.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "").slice(0, 24) || "address";

export const handlers: RequestHandler[] = [
  route("account.me", ({ request }) => ok(meView(requireCustomer(request)))),

  route("account.update", async ({ request }) => {
    const u = requireCustomer(request);
    const b = await body<{ name?: string; email?: string; phone?: string; lang?: Lang; currentPassword?: string; password?: string }>(request);
    const fields: Record<string, string> = {};
    if (b.name !== undefined && !String(b.name).trim()) fields.name = "Full name is required";
    if (b.email !== undefined && b.email !== "" && !EMAIL_RE.test(String(b.email).trim())) fields.email = "Enter a valid email address";
    if (b.phone !== undefined && b.phone !== "" && !normalizeMyPhone(b.phone)) fields.phone = "Enter a valid Malaysian mobile number";
    if (b.lang !== undefined && !["en", "zh", "ms"].includes(b.lang)) fields.lang = "Choose English, 中文 or Bahasa Melayu";
    if (b.password !== undefined && String(b.password).length < 8) fields.password = "Password must be at least 8 characters";
    if (Object.keys(fields).length) return invalid(fields);
    if (b.password !== undefined && u.password && b.currentPassword !== u.password) {
      return problem(403, "FORBIDDEN", "WRONG_PASSWORD", "Current password is incorrect", { currentPassword: "Current password is incorrect" });
    }
    const email = b.email !== undefined ? String(b.email).trim() : undefined;
    if (email && users().some((x) => x.id !== u.id && x.status !== "deleted" && x.email.toLowerCase() === email.toLowerCase())) {
      return problem(409, "CONFLICT", "EMAIL_TAKEN", "That e-mail is already registered", { email: "That e-mail is already registered" });
    }
    if (b.name !== undefined) u.name = String(b.name).trim();
    if (email !== undefined) u.email = email;
    if (b.phone !== undefined) u.phone = b.phone ? normalizeMyPhone(b.phone)! : "";
    if (b.lang !== undefined) u.lang = b.lang;
    if (b.password !== undefined) u.password = String(b.password);
    persist();
    return ok(publicUser(u));
  }),

  route("account.addresses", ({ request }) => ok(addressBook(requireCustomer(request).id))),

  route("account.saveAddress", async ({ request, params }) => {
    const u = requireCustomer(request);
    const id = String(params.id);
    const { value, fields } = validateAddress(await body(request));
    const list = (addresses()[u.id] ??= []);
    const existing = id === "new" ? undefined : list.find((a) => a.id === id);
    if (id !== "new" && !existing) return notFound("Address", id);
    if (Object.keys(fields).length) return invalid(fields);
    if (list.some((a) => a.id !== id && a.label.toLowerCase() === value.label.toLowerCase())) {
      return problem(409, "CONFLICT", "LABEL_TAKEN", `You already have an address called “${value.label}”`, { label: `You already have an address called “${value.label}”` });
    }
    if (list.length >= 10 && !existing) return conflict("TOO_MANY_ADDRESSES", "You can save up to 10 addresses.");
    let saved: Address;
    if (existing) {
      Object.assign(existing, value, { line2: value.line2 || "" });
      saved = existing;
    } else {
      let newId = slug(value.label);
      while (list.some((a) => a.id === newId)) newId = `${slug(value.label)}-${Math.random().toString(36).slice(2, 6)}`;
      saved = { id: newId, ...value };
      list.push(saved);
    }
    // the first address is always preferred; unticking the only preferred one keeps it preferred
    if (saved.preferred) list.forEach((a) => (a.preferred = a.id === saved.id));
    else if (!list.some((a) => a.preferred)) saved.preferred = true;
    delete saved.zone;
    persist();
    return ok(addressView(saved));
  }),

  route("account.deleteAddress", ({ request, params }) => {
    const u = requireCustomer(request);
    const list = addresses()[u.id] ?? [];
    const i = list.findIndex((a) => a.id === String(params.id));
    if (i < 0) return notFound("Address", params.id);
    const [gone] = list.splice(i, 1);
    if (gone.preferred && list.length) list[0].preferred = true;
    persist();
    return ok({ deleted: gone.id, preferredAddressId: list.find((a) => a.preferred)?.id ?? null });
  }),

  route("account.consents", async ({ request }) => {
    const u = requireCustomer(request);
    const b = await body<{ pdpa?: boolean; marketing?: boolean }>(request);
    const p = profileOf(u.id);
    if (b.pdpa === false) return problem(422, "BUSINESS_RULE", "PDPA_REQUIRED", "We need your PDPA consent to deliver orders. To withdraw it, delete your account.");
    p.consents = { pdpa: true, marketing: b.marketing ?? p.consents.marketing, at: nowIso() };
    persist();
    return ok(p.consents);
  }),

  // guests too: the choice is also kept in the browser; for customers it is saved on the account
  route("account.cookies", async ({ request }) => {
    const b = await body<{ analytics?: boolean; marketing?: boolean }>(request);
    const choice = { essential: true as const, analytics: b.analytics === true, marketing: b.marketing === true, at: nowIso() };
    const u = currentUser(request);
    if (u?.kind === "customer") {
      profileOf(u.id).cookies = choice;
      persist();
    }
    return ok({ saved: true, ...choice });
  }),

  route("account.einvoiceProfile", async ({ request }) => {
    const u = requireCustomer(request);
    const b = await body<Record<string, unknown>>(request);
    const s = (k: string) => String(b[k] ?? "").trim();
    const value: EInvoiceProfile = { name: s("name"), tin: s("tin").toUpperCase(), idNo: s("idNo"), email: s("email"), address: s("address") };
    const fields: Record<string, string> = {};
    if (!value.name) fields.name = "Required";
    if (!/^(IG|C|D|E|F|FA|PT|TA|TC|TN|TR|TP|J|LE)\d{8,13}$/.test(value.tin)) fields.tin = "Enter your LHDN TIN, e.g. IG12345678090 or C1234567890";
    if (!EMAIL_RE.test(value.email)) fields.email = "Enter a valid email address";
    if (Object.keys(fields).length) return invalid(fields);
    profileOf(u.id).einvoice = value;
    persist();
    return ok(value);
  }),

  route("account.cards", ({ request }) => ok(profileOf(requireCustomer(request).id).cards)),

  route("account.removeCard", ({ request, params }) => {
    const p = profileOf(requireCustomer(request).id);
    const i = p.cards.findIndex((c) => c.id === String(params.id));
    if (i < 0) return notFound("Card", params.id);
    const [gone] = p.cards.splice(i, 1);
    if (gone.default && p.cards.length) p.cards[0].default = true;
    persist();
    return noContent();
  }),

  // PDPA access request: the first call starts the export, later calls report its status (ready after a few seconds)
  route("account.export", ({ request }) => {
    const u = requireCustomer(request);
    const p = profileOf(u.id);
    const now = Date.now();
    const req = p.exportRequest;
    if (!req || now - new Date(req.readyAt).getTime() > 864e5) {
      p.exportRequest = { requestedAt: nowIso(), readyAt: new Date(now + 4000).toISOString() };
      persist();
      return ok({ status: "processing", requestedAt: p.exportRequest.requestedAt, url: null, expiresAt: null });
    }
    if (now < new Date(req.readyAt).getTime()) return ok({ status: "processing", requestedAt: req.requestedAt, url: null, expiresAt: null });
    const data = {
      exportedAt: nowIso(),
      profile: meView(u),
      addresses: addresses()[u.id] ?? [],
      orders: orders().filter((o) => o.customerId === u.id),
      wallet: wallets()[u.id]?.entries ?? [],
      points: points()[u.id] ?? [],
      notifications: notifications()[u.id] ?? [],
      cookies: p.cookies,
    };
    const url = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: "application/json" }));
    return ok({ status: "ready", requestedAt: req.requestedAt, url, expiresAt: new Date(new Date(req.readyAt).getTime() + 864e5).toISOString() });
  }),

  route("account.delete", async ({ request }) => {
    const u = requireCustomer(request);
    const b = await body<{ reason?: string; password?: string }>(request);
    if (u.password && b.password !== u.password) {
      return problem(403, "FORBIDDEN", "WRONG_PASSWORD", "Password is incorrect", { password: "Password is incorrect" });
    }
    let anonymised = 0;
    for (const o of orders()) {
      if (o.customerId !== u.id) continue;
      o.customerId = null;
      o.contact = { fullName: "Deleted customer", email: "", phone: "" };
      if (o.fulfilment.address) o.fulfilment.address = { ...o.fulfilment.address, fullName: "Deleted customer", phone: "" };
      anonymised++;
    }
    delete addresses()[u.id];
    delete wallets()[u.id];
    delete points()[u.id];
    delete notifications()[u.id];
    delete notificationPrefs()[u.id];
    delete profiles()[u.id];
    const all = sessions();
    for (let i = all.length - 1; i >= 0; i--) if (all[i].userId === u.id) all.splice(i, 1);
    Object.assign(u, { status: "deleted", name: "Deleted customer", email: "", phone: "", password: undefined });
    persist();
    return ok({ deleted: true, ordersAnonymised: anonymised }, { status: 202 });
  }),
];
