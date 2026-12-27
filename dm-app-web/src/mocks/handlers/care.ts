/* Mock handlers: claims.create, claims.uploadPhoto, claims.mine (report a problem with delivered items).
 * Admin review (admin.claims.*) belongs to admin-orders: import `claims` from here, don't define a second slice. */
import type { RequestHandler } from "msw";
import { defineSlice, nextId, nowIso, persist } from "../db";
import { body, conflict, created, invalid, notFound, ok, problem, query, requireCustomer, route } from "../http";
import { deliveredAt, ownOrder } from "./orders";
import { pushNotification } from "./notifications";

export const CLAIM_WINDOW_DAYS = 3;
export const CLAIM_REASONS = ["Not fresh / spoiled", "Damaged or leaking", "Missing item", "Wrong item or cut", "Weight much lower than ordered", "Other"];
export const CLAIM_RESOLUTIONS = ["wallet", "original", "replace"] as const;
const MAX_PHOTO_BYTES = 5 * 1024 * 1024;

export interface ClaimItemRecord {
  index: number;
  productId: string;
  name: string;
  variant: string;
  qty: number;
  reason: string;
  amount: number;
}
export interface ClaimRecord {
  id: string;
  orderId: string;
  customerId: string;
  customer: string;
  items: ClaimItemRecord[];
  note: string;
  photos: string[];
  resolution: (typeof CLAIM_RESOLUTIONS)[number];
  amount: number;
  status: "open" | "approved" | "rejected";
  reply?: string;
  refundAmount?: number;
  createdAt: string;
  resolvedAt?: string | null;
}

export const claims = defineSlice<ClaimRecord[]>("claims", () => [
  {
    id: "CLM-466123", orderId: "DM-888801", customerId: "usr_1001", customer: "John Daily",
    items: [{ index: 1, productId: "tiger-prawns", name: "Tiger Prawns", variant: "500 g", qty: 1, reason: "Not fresh / spoiled", amount: 15 }],
    note: "A few prawns smelled off when I opened the box.", photos: [], resolution: "wallet", amount: 15,
    status: "approved", reply: "Sorry about that! Refunded to your wallet.", refundAmount: 15,
    createdAt: new Date(Date.now() - 10.5 * 864e5).toISOString(), resolvedAt: new Date(Date.now() - 10 * 864e5).toISOString(),
  },
]);

const round2 = (n: number) => Math.round(n * 100) / 100;

function claimView(c: ClaimRecord) {
  return { ...c, refundAmount: c.refundAmount ?? (c.status === "approved" ? c.amount : 0), reply: c.reply ?? null };
}

export const handlers: RequestHandler[] = [
  route("claims.mine", ({ request }) => {
    const u = requireCustomer(request);
    const orderId = query(request).get("orderId");
    const list = claims()
      .filter((c) => c.customerId === u.id && (!orderId || c.orderId === orderId))
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
      .map(claimView);
    return ok(list);
  }),

  route("claims.uploadPhoto", async ({ request }) => {
    requireCustomer(request);
    let file: File | null = null;
    try {
      const form = await request.formData();
      const f = form.get("file");
      file = f instanceof File ? f : null;
    } catch {
      file = null;
    }
    if (!file) return invalid({ file: "Choose a photo to upload" });
    if (!file.type.startsWith("image/")) return invalid({ file: "Photos must be images (JPG, PNG or WebP)" });
    if (file.size > MAX_PHOTO_BYTES) return problem(413, "VALIDATION_FAILED", "FILE_TOO_LARGE", "Photos can be up to 5 MB", { file: "Photos can be up to 5 MB" });
    // the mock keeps the (already resized) photo as a data URL so it survives a reload
    const bytes = new Uint8Array(await file.arrayBuffer());
    let bin = "";
    for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
    return created({ url: `data:${file.type};base64,${btoa(bin)}` });
  }),

  route("claims.create", async ({ request, params }) => {
    const u = requireCustomer(request);
    const o = ownOrder(u.id, String(params.id));
    if (!o) return notFound("Order", params.id);
    if (o.status !== "delivered") return conflict("NOT_DELIVERED", "You can report a problem once the order is delivered.");
    const at = deliveredAt(o);
    if (!at || Date.now() - new Date(at).getTime() > CLAIM_WINDOW_DAYS * 864e5) {
      return conflict("WINDOW_CLOSED", `Problems can be reported within ${CLAIM_WINDOW_DAYS} days of delivery.`);
    }
    const b = await body<{ items?: { index?: number; qty?: number; reason?: string }[]; note?: string; photos?: string[]; resolution?: string }>(request);
    const picked = Array.isArray(b.items) ? b.items : [];
    if (!picked.length) return invalid({ items: "Choose at least one item and a reason." });
    const resolution = CLAIM_RESOLUTIONS.find((r) => r === b.resolution);
    if (!resolution) return invalid({ resolution: "Choose how we should fix it" });

    // quantities already reported (and not rejected) per order line
    const already = new Map<number, number>();
    for (const c of claims()) {
      if (c.orderId !== o.id || c.status === "rejected") continue;
      for (const it of c.items) already.set(it.index, (already.get(it.index) ?? 0) + it.qty);
    }
    const fields: Record<string, string> = {};
    const items: ClaimItemRecord[] = [];
    const seen = new Set<number>();
    picked.forEach((p, k) => {
      const index = Number(p.index);
      const line = Number.isInteger(index) ? o.items[index] : undefined;
      if (!line || seen.has(index)) {
        fields[`items.${k}.index`] = "That item isn't part of this order";
        return;
      }
      seen.add(index);
      const qty = Number(p.qty);
      const left = line.qty - (already.get(index) ?? 0);
      if (!Number.isInteger(qty) || qty < 1 || qty > left) {
        fields[`items.${k}.qty`] = left > 0 ? `Choose 1 to ${left}` : "You already reported this item";
        return;
      }
      const reason = String(p.reason ?? "");
      if (!CLAIM_REASONS.includes(reason)) {
        fields[`items.${k}.reason`] = "Choose a reason";
        return;
      }
      const lineTotal = line.finalTotal ?? line.lineTotal;
      items.push({ index, productId: line.productId, name: line.name, variant: line.variant, qty, reason, amount: round2((lineTotal * qty) / line.qty) });
    });
    if (Object.keys(fields).length) return problem(400, "VALIDATION_FAILED", "ITEM_NOT_IN_ORDER", "Check the items you picked", fields);
    const photos = (Array.isArray(b.photos) ? b.photos : []).map(String).slice(0, 5);
    const claim: ClaimRecord = {
      id: `CLM-${nextId("claim", 466124)}`,
      orderId: o.id,
      customerId: u.id,
      customer: u.name,
      items,
      note: String(b.note ?? "").trim().slice(0, 1000),
      photos,
      resolution,
      amount: round2(items.reduce((s, i) => s + i.amount, 0)),
      status: "open",
      createdAt: nowIso(),
      resolvedAt: null,
    };
    claims().unshift(claim);
    pushNotification(u.id, { type: "order", title: "Problem report received", body: `We're checking ${claim.id} for order ${o.id}. We usually reply within 24 hours.`, link: `/account/orders/${o.id}`, orderId: o.id });
    persist();
    return created(claimView(claim));
  }),
];
