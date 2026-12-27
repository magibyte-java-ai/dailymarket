/* Mock handlers: wallet.get, points.get, referral.get / invite / redeem.
 * Ledgers live in shared-commerce (wallets, points); referral codes and invites live here (referrals). */
import type { RequestHandler } from "msw";
import { defineSlice, nextId, nowIso, persist } from "../db";
import { body, created, invalid, ok, problem, requireCustomer, route } from "../http";
import { users } from "../shared";
import { loyaltySettings, points, pointsBalance, walletBalance, wallets, type LedgerEntry } from "../shared-commerce";
import { normalizeMyPhone } from "./auth";
import { pushNotification } from "./notifications";

export interface ReferralInvite {
  name: string;
  status: "invited" | "joined" | "completed";
  reward: number;
  at: string;
}
export interface ReferralRecord {
  code: string;
  redeemed: { code: string; at: string } | null;
  invites: ReferralInvite[];
}

const ago = (days: number) => new Date(Date.now() - days * 864e5).toISOString();

export const referrals = defineSlice<Record<string, ReferralRecord>>("referrals", () => ({
  usr_1001: {
    code: "JOHNDAILY10",
    redeemed: null,
    invites: [
      { name: "Nur Aina", status: "completed", reward: 20, at: "2026-10-02T10:00:00+08:00" },
      { name: "Ravi K.", status: "joined", reward: 0, at: ago(4) },
      { name: "mei.ling@example.com", status: "invited", reward: 0, at: ago(1) },
    ],
  },
  usr_1002: { code: "AINA10", redeemed: { code: "JOHNDAILY10", at: "2026-10-01T10:00:00+08:00" }, invites: [] },
  usr_1003: { code: "RAVI10", redeemed: null, invites: [] },
  usr_1004: { code: "MEILING10", redeemed: null, invites: [] },
}));

/** The customer's referral record (a code is made up from their name the first time). */
export function referralOf(userId: string): ReferralRecord {
  const all = referrals();
  if (!all[userId]) {
    const u = users().find((x) => x.id === userId);
    const base = (u?.name.split(" ")[0] ?? "FRIEND").toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 10) || "FRIEND";
    let code = `${base}10`;
    while (Object.values(all).some((r) => r.code === code)) code = `${base}${Math.floor(10 + Math.random() * 90)}`;
    all[userId] = { code, redeemed: null, invites: [] };
    persist();
  }
  return all[userId];
}

/** Adds a wallet entry (positive = credit). */
export function addWalletEntry(userId: string, amount: number, reason: string, ref?: string): LedgerEntry {
  const all = wallets();
  all[userId] ??= { frozen: false, entries: [] };
  const entry: LedgerEntry = { id: `w${nextId("wallet", 100)}`, at: nowIso(), amount: Math.round(amount * 100) / 100, reason, ref };
  all[userId].entries.push(entry);
  persist();
  return entry;
}

function walletType(e: LedgerEntry): "refund" | "referral" | "credit" | "debit" | "spend" {
  const r = e.reason.toLowerCase();
  if (r.includes("refund")) return "refund";
  if (r.includes("referral")) return "referral";
  if (e.amount < 0) return r.includes("used on") ? "spend" : "debit";
  return "credit";
}

function pointsType(e: LedgerEntry): "earn" | "redeem" | "restore" | "pending" {
  if (e.status === "pending") return "pending";
  if (e.amount < 0) return "redeem";
  return e.reason.toLowerCase().includes("return") || e.reason.toLowerCase().includes("restor") ? "restore" : "earn";
}

const byNewest = (a: { at: string }, b: { at: string }) => b.at.localeCompare(a.at);

export const handlers: RequestHandler[] = [
  route("wallet.get", ({ request }) => {
    const u = requireCustomer(request);
    const w = wallets()[u.id] ?? { frozen: false, entries: [] };
    return ok({
      balance: walletBalance(u.id),
      currency: "MYR",
      frozen: w.frozen,
      txns: [...w.entries].sort(byNewest).map((e) => ({ id: e.id, type: walletType(e), amount: e.amount, note: e.reason, ref: e.ref ?? null, at: e.at })),
    });
  }),

  route("points.get", ({ request }) => {
    const u = requireCustomer(request);
    const s = loyaltySettings();
    const ledger = points()[u.id] ?? [];
    const balance = pointsBalance(u.id);
    return ok({
      balance,
      pending: ledger.filter((e) => e.status === "pending").reduce((n, e) => n + e.amount, 0),
      valueRM: Math.round(balance * s.pointValue * 100) / 100,
      rules: { earnPerRM: s.pointsPerRinggit, redeemPointsPerRM: Math.round(1 / s.pointValue), minRedeem: s.minPointsToRedeem, maxShareOfItems: s.maxRedeemRatio },
      txns: [...ledger].sort(byNewest).map((e) => ({ id: e.id, type: pointsType(e), points: e.amount, note: e.reason, ref: e.ref ?? null, status: e.status ?? "available", at: e.at })),
    });
  }),

  route("referral.get", ({ request }) => {
    const u = requireCustomer(request);
    const r = referralOf(u.id);
    const s = loyaltySettings();
    const origin = new URL(request.url).origin;
    return ok({
      code: r.code,
      reward: s.referralReward,
      minOrder: s.referralMinSpend,
      shareUrl: `${origin}/?ref=${encodeURIComponent(r.code)}`,
      redeemed: r.redeemed,
      invites: [...r.invites].sort(byNewest),
    });
  }),

  route("referral.invite", async ({ request }) => {
    const u = requireCustomer(request);
    const b = await body<{ to?: string }>(request);
    const to = String(b.to ?? "").trim();
    const isEmail = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(to);
    const phone = normalizeMyPhone(to);
    if (!isEmail && !phone) return invalid({ to: "Enter your friend's e-mail or Malaysian mobile number" });
    const who = isEmail ? to.toLowerCase() : phone!;
    if (who === u.email.toLowerCase() || who === normalizeMyPhone(u.phone)) return invalid({ to: "That's you! Invite a friend instead." });
    const r = referralOf(u.id);
    if (r.invites.some((i) => i.name.toLowerCase() === who)) return problem(409, "CONFLICT", "ALREADY_INVITED", "You already invited this friend.", { to: "You already invited this friend." });
    const invite: ReferralInvite = { name: who, status: "invited", reward: 0, at: nowIso() };
    r.invites.unshift(invite);
    persist();
    return created(invite);
  }),

  route("referral.redeem", async ({ request }) => {
    const u = requireCustomer(request);
    const b = await body<{ code?: string }>(request);
    const code = String(b.code ?? "").trim().toUpperCase();
    const mine = referralOf(u.id);
    if (!code) return invalid({ code: "Enter a referral code" });
    if (mine.redeemed) return problem(409, "CONFLICT", "ALREADY_REDEEMED", "You already used a referral code.", { code: "You already used a referral code." });
    if (code === mine.code) return problem(400, "VALIDATION_FAILED", "OWN_CODE", "You can't use your own code.", { code: "You can't use your own code." });
    const ownerId = Object.entries(referrals()).find(([, r]) => r.code === code)?.[0];
    if (!ownerId) return problem(404, "NOT_FOUND", "NOT_FOUND", "That referral code is not valid.", { code: "That referral code is not valid." });
    const s = loyaltySettings();
    mine.redeemed = { code, at: nowIso() };
    addWalletEntry(u.id, s.referralReward, `Welcome credit from referral code ${code} (orders over RM${s.referralMinSpend})`, code);
    const owner = referralOf(ownerId);
    owner.invites.unshift({ name: u.name || "A friend", status: "joined", reward: 0, at: nowIso() });
    pushNotification(u.id, { type: "promo", title: "Referral credit added", body: `RM${s.referralReward.toFixed(2)} is in your DailyMarket wallet.`, link: "/account/rewards?tab=wallet" });
    persist();
    return ok({ wallet: { balance: walletBalance(u.id) }, message: `RM${s.referralReward.toFixed(2)} added to your wallet.` });
  }),
];
