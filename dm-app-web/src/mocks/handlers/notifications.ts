/* Mock handlers: notifications.list, notifications.read, notifications.prefs. (notifications.send is admin-people's.)
 * Exports the notification slices and pushNotification() so orders, claims, loyalty and admin can notify shoppers. */
import type { RequestHandler } from "msw";
import { defineSlice, nextId, nowIso, persist } from "../db";
import { body, invalid, ok, paged, query, requireCustomer, route } from "../http";

export type NotificationType = "order" | "promo" | "stock";
export type NotificationChannel = "email" | "sms" | "whatsapp" | "push";

export interface NotificationRecord {
  id: string;
  type: NotificationType;
  title: string;
  body: string;
  /** in-app path, e.g. /account/orders/DM-888802 */
  link?: string | null;
  orderId?: string | null;
  at: string;
  read: boolean;
  channels: NotificationChannel[];
}

export type NotificationPrefs = Record<NotificationType, Record<NotificationChannel, boolean>>;

export const NOTIFICATION_TYPES: NotificationType[] = ["order", "promo", "stock"];
export const NOTIFICATION_CHANNELS: NotificationChannel[] = ["email", "sms", "whatsapp", "push"];

export const DEFAULT_NOTIFICATION_PREFS: NotificationPrefs = {
  order: { email: true, sms: false, whatsapp: true, push: true },
  promo: { email: true, sms: false, whatsapp: false, push: true },
  stock: { email: true, sms: false, whatsapp: false, push: true },
};

const ago = (days: number) => new Date(Date.now() - days * 864e5).toISOString();

/** customer id → notifications (newest first). */
export const notifications = defineSlice<Record<string, NotificationRecord[]>>("notifications", () => ({
  usr_1001: [
    { id: "nt_1", type: "order", title: "Out for delivery", body: "Order DM-888802 is on the way with Ahmad Faizal.", link: "/account/orders/DM-888802", orderId: "DM-888802", at: ago(0.2), read: false, channels: ["push", "whatsapp"] },
    { id: "nt_2", type: "promo", title: "Flash sale: 15% off shellfish", body: "Prawns, crabs and squid, ends in 3 days.", link: "/shop?cat=shellfish", orderId: null, at: ago(1), read: false, channels: ["push", "email"] },
    { id: "nt_3", type: "order", title: "Order received", body: "We got order DM-888803. Pay the driver in cash when it arrives.", link: "/account/orders/DM-888803", orderId: "DM-888803", at: ago(0.05), read: false, channels: ["push", "email"] },
    { id: "nt_4", type: "order", title: "Delivered", body: "Order DM-888801 was delivered. Rate your items!", link: "/account/orders/DM-888801", orderId: "DM-888801", at: ago(11.5), read: true, channels: ["push", "email"] },
    { id: "nt_5", type: "promo", title: "Referral credit added", body: "RM20.00 is in your DailyMarket wallet. Nur Aina joined with your code.", link: "/account/rewards?tab=wallet", orderId: null, at: ago(50), read: true, channels: ["push", "email"] },
    { id: "nt_6", type: "order", title: "Order canceled", body: "Order DM-888804 was canceled. RM15.00 was refunded to your wallet.", link: "/account/orders/DM-888804", orderId: "DM-888804", at: ago(20), read: true, channels: ["email"] },
    { id: "nt_7", type: "stock", title: "Back in stock", body: "Tiger Prawns are available again.", link: "/product/tiger-prawns", orderId: null, at: ago(25), read: true, channels: ["push"] },
  ],
}));

/** customer id → channel choices per type. */
export const notificationPrefs = defineSlice<Record<string, NotificationPrefs>>("notificationPrefs", () => ({}));

export const prefsFor = (customerId: string): NotificationPrefs => notificationPrefs()[customerId] ?? structuredClone(DEFAULT_NOTIFICATION_PREFS);

/** Adds a notification for a customer, sent on the channels they chose for that type. Returns it. */
export function pushNotification(
  customerId: string,
  n: { type: NotificationType; title: string; body: string; link?: string | null; orderId?: string | null },
): NotificationRecord {
  const prefs = prefsFor(customerId)[n.type];
  const record: NotificationRecord = {
    id: `nt_${nextId("notification", 100)}`,
    type: n.type,
    title: n.title,
    body: n.body,
    link: n.link ?? null,
    orderId: n.orderId ?? null,
    at: nowIso(),
    read: false,
    channels: NOTIFICATION_CHANNELS.filter((c) => prefs[c]),
  };
  const all = notifications();
  all[customerId] = [record, ...(all[customerId] ?? [])];
  persist();
  return record;
}

export const unreadCount = (customerId: string) => (notifications()[customerId] ?? []).filter((n) => !n.read).length;

function parsePrefs(raw: unknown): NotificationPrefs | null {
  if (!raw || typeof raw !== "object") return null;
  const src = raw as Record<string, Record<string, unknown> | undefined>;
  const out = structuredClone(DEFAULT_NOTIFICATION_PREFS);
  for (const type of NOTIFICATION_TYPES) {
    const row = src[type];
    if (!row || typeof row !== "object") return null;
    for (const ch of NOTIFICATION_CHANNELS) out[type][ch] = row[ch] === true;
  }
  return out;
}

export const handlers: RequestHandler[] = [
  route("notifications.list", ({ request }) => {
    const user = requireCustomer(request);
    const q = query(request);
    let list = [...(notifications()[user.id] ?? [])].sort((a, b) => b.at.localeCompare(a.at));
    if (q.get("unread") === "true") list = list.filter((n) => !n.read);
    return paged(request, list, { unread: unreadCount(user.id) });
  }),

  route("notifications.read", async ({ request }) => {
    const user = requireCustomer(request);
    const b = await body<{ ids?: string[]; all?: boolean }>(request);
    const ids = Array.isArray(b.ids) ? b.ids.map(String) : [];
    if (!b.all && !ids.length) return invalid({ ids: "Choose which notifications to mark as read" });
    for (const n of notifications()[user.id] ?? []) if (b.all || ids.includes(n.id)) n.read = true;
    persist();
    return ok({ unread: unreadCount(user.id) });
  }),

  route("notifications.prefs", async ({ request }) => {
    const user = requireCustomer(request);
    const prefs = parsePrefs(await body(request));
    if (!prefs) return invalid({ prefs: "Send a choice for every notification type and channel" });
    // updates for orders in progress are always shown in the app, whatever the channels
    notificationPrefs()[user.id] = prefs;
    persist();
    return ok({ saved: true, prefs });
  }),
];
