/* Mock handlers: orders.track (prototype/js/views/tracking.js). */
import type { RequestHandler } from "msw";
import type { Order, OrderStatus } from "@/api/types";
import { cartKey, currentUser, ok, problem, query, route } from "../http";
import { orders, type OrderRecord } from "../shared";
import { deliveryConfig } from "../shared-commerce";
import { statusLabel } from "./order-view";
import { isoDate, parseDate } from "./delivery-rules";

const FLOW: OrderStatus[] = ["ordered", "confirmed", "packed", "in_transit", "delivered"];
const HELP = { whatsapp: "https://wa.me/60123456789", phone: "+60 3-1234 5678" };
const normPhone = (s: string) => s.replace(/\D/g, "").replace(/^60/, "0");
const fmtLong = (d: string) => parseDate(d).toLocaleDateString("en-MY", { weekday: "long", day: "numeric", month: "short" });
/** prototype tracking.js: "Tue 25 Nov, 9:05 am" */
const fmtWhen = (iso: string) =>
  `${new Date(iso).toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" })}, ${new Date(iso).toLocaleTimeString("en-GB", { hour: "numeric", minute: "2-digit", hour12: true })}`;

const atOf = (o: Order, status: OrderStatus) => [...(o.history ?? [])].reverse().find((h) => h.status === status)?.at ?? null;

export function trackingInfo(o: OrderRecord, now = new Date()) {
  const pickup = o.fulfilment.type === "pickup";
  const canceled = o.status === "canceled";
  const labels = pickup ? ["Order placed", "Confirmed", "Packed", "Ready for pickup", "Collected"] : ["Order placed", "Confirmed", "Packed", "Out for delivery", "Delivered"];
  const reached = canceled ? Math.max(0, ...(o.history ?? []).map((h) => FLOW.indexOf(h.status))) : FLOW.indexOf(o.status);
  const steps = FLOW.map((id, i) => ({
    id,
    label: labels[i],
    done: !canceled && i <= reached,
    current: !canceled && i === reached,
    at: atOf(o, id) ?? (i === 0 ? o.createdAt : null),
  }));

  const store = o.fulfilment.store ?? deliveryConfig().pickupStores[0] ?? null;
  const f = o.fulfilment;
  let estimate: { title: string; text: string; date?: string | null; window?: string | null };
  if (canceled) {
    const refund = o.refunds?.[0];
    estimate = { title: "Order canceled", text: refund ? `Refund of RM${refund.amount.toFixed(2)} ${refund.status === "processing" ? "in progress (3–7 working days)" : "completed"}.` : "This order will not be delivered." };
  } else if (o.status === "delivered") {
    const when = atOf(o, "delivered");
    estimate = { title: pickup ? "Collected" : "Delivered", text: when ? fmtWhen(when) : "" };
  } else if (pickup) {
    estimate = { title: o.status === "in_transit" ? "Ready for pickup" : "Pickup", text: `${f.date ? fmtLong(f.date) : "Pickup day"}${f.slot ? `, ${f.slot}` : ""} · ${store?.name ?? "DailyMart"}`, date: f.date, window: f.slot };
  } else if (f.method === "express") {
    estimate = { title: o.status === "in_transit" ? "Arriving soon" : "Arriving today", text: "Within 4 hours of dispatch", date: f.date, window: "Within 4 hours" };
  } else {
    const date = f.date ?? (o.status === "in_transit" ? isoDate(now) : isoDate(new Date(new Date(o.createdAt).getTime() + 864e5)));
    const window = f.slot ?? "9 am – 6 pm";
    const today = date === isoDate(now);
    estimate = {
      title: o.status === "in_transit" && today ? "Arriving today" : o.status === "in_transit" ? "On the way" : "Estimated delivery",
      text: `${today ? "Today" : fmtLong(date)}, ${window}`,
      date,
      window,
    };
  }

  // simulated live position while out for delivery (real: driver app GPS)
  let live: { progress: number; distanceKm: number; etaMinutes: number; updatedAt: string } | null = null;
  if (o.status === "in_transit" && !pickup && o.tracking?.driver) {
    const out = atOf(o, "in_transit");
    const mins = out ? (now.getTime() - new Date(out).getTime()) / 60000 : 0;
    const progress = Math.min(0.92, Math.max(0.08, mins / 120));
    const km = Math.max(0.4, (1 - progress) * 9.5);
    live = { progress, distanceKm: Math.round(km * 10) / 10, etaMinutes: Math.max(3, Math.round(km * 3.2 + 2)), updatedAt: now.toISOString() };
  }

  const tr = o.tracking;
  const addr = f.address;
  const describe = (status: OrderStatus, by?: string, note?: string | null): [string, string] => {
    switch (status) {
      case "ordered": return ["Order placed", `We received order ${o.id}${["unpaid", "pending", "failed"].includes(o.payment.status) ? " — waiting for payment" : o.payment.status === "cod_due" ? " — pay on delivery" : " and your payment"}.`];
      case "confirmed": return ["Order confirmed", "The store accepted your order and is preparing it."];
      case "packed": return ["Packed", `Your items were cut, cleaned and packed at ${store?.name ?? "DailyMart"}.`];
      case "in_transit": return pickup ? ["Ready for pickup", `Show collection code ${tr?.collectionCode ?? "—"} at ${store?.name ?? "the store"}.`] : ["Out for delivery", tr?.driver ? `${tr.driver.name} (${tr.driver.vehicle ?? "van"}) is on the way.` : "Your order is on the way."];
      case "delivered": return pickup ? ["Collected", `Collected at ${store?.name ?? "the store"}.`] : ["Delivered", `Delivered to ${addr ? [addr.line1, addr.postcode].filter(Boolean).join(", ") : "your address"}.`];
      case "canceled": return ["Canceled", by === "customer" ? `You canceled this order${note ? `: ${note}` : "."}` : `Canceled by DailyMarket${note ? `: ${note}` : "."}`];
    }
  };
  const events = (o.history ?? []).map((h) => {
    const [title, text] = describe(h.status, h.by, h.note);
    return { status: h.status as string, title, text, at: h.at };
  });
  for (const r of o.refunds ?? []) events.push({ status: "refund", title: "Refund started", text: `RM${r.amount.toFixed(2)} back to your ${r.to === "wallet" ? "DailyMarket wallet" : "original payment method"} in 3–7 working days.`, at: r.at });
  events.sort((a, b) => new Date(b.at).getTime() - new Date(a.at).getTime());

  const method = deliveryConfig().shipping.find((m) => m.id === f.method);
  return {
    orderId: o.id,
    status: o.status,
    statusLabel: statusLabel(o),
    fulfilmentType: f.type,
    estimate,
    steps,
    tracking: tr ?? null,
    live,
    events,
    canCancel: o.status === "ordered" || o.status === "confirmed",
    help: HELP,
    payment: { status: o.payment.status, method: o.payment.method },
    total: o.totals.total,
    itemCount: o.items.reduce((s, i) => s + i.qty, 0),
    details: pickup
      ? { store, name: o.contact.fullName, date: f.date ?? null, slot: f.slot ?? null }
      : {
          address: addr ? [addr.line1, addr.line2, addr.city, addr.postcode].filter(Boolean).join(", ") : null,
          recipient: [addr?.fullName ?? o.contact.fullName, addr?.phone ?? o.contact.phone].filter(Boolean).join(" · "),
          method: `${method?.label ?? f.method}${f.slot ? ` · ${f.slot}` : ""}`,
          zone: f.zone ? `${f.zone.id} · ${f.zone.name}` : null,
        },
  };
}

export const handlers: RequestHandler[] = [
  route("orders.track", ({ request, params }) => {
    const id = String(params.id).trim().toUpperCase();
    const o = orders().find((x) => x.id.toUpperCase() === id);
    const notFoundMsg = () => problem(404, "NOT_FOUND", "NOT_FOUND", `We couldn't find order ${id}. Check the number in your confirmation e-mail.`);
    if (!o) return notFoundMsg();
    const user = currentUser(request);
    const owner = (user?.kind === "customer" && o.customerId === user.id) || (!o.customerId && !!o.cartId && o.cartId === cartKey(request));
    if (!owner) {
      const contact = (query(request).get("contact") ?? "").trim();
      if (!contact) return user ? notFoundMsg() : problem(400, "VALIDATION_FAILED", "CONTACT_REQUIRED", "Enter the e-mail or mobile number you used at checkout.", { contact: "Enter your e-mail or mobile number." });
      const match = contact.includes("@") ? contact.toLowerCase() === o.contact.email.toLowerCase() : normPhone(contact) === normPhone(o.contact.phone) && normPhone(contact).length >= 9;
      if (!match) return problem(403, "FORBIDDEN", "CONTACT_MISMATCH", "The e-mail or mobile number doesn't match this order.");
    }
    return ok(trackingInfo(o));
  }),
];

