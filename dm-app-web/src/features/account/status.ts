/* Order status mapping for shoppers (prototype: DM.store.customerStatus + account.js STATUS chips) and claim rules. */
import type { CustomerOrderStatus, Order, OrderStatus } from "@/api/types";

/** Customer-facing status: Unpaid / Processing / Shipping / Delivered / Canceled. Prefers the server's value. */
export function customerStatusOf(o: Pick<Order, "status" | "payment"> & { customerStatus?: CustomerOrderStatus }): CustomerOrderStatus {
  if (o.customerStatus) return o.customerStatus;
  if (o.status === "canceled") return "canceled";
  if (o.status === "delivered") return "delivered";
  if (o.status === "in_transit") return "shipping";
  if (["unpaid", "pending", "failed"].includes(o.payment.status)) return "unpaid";
  return "processing";
}

export const CUSTOMER_STATUS: Record<CustomerOrderStatus, { label: string; className: string }> = {
  unpaid: { label: "Unpaid", className: "bg-rose-50 text-rose-600" },
  processing: { label: "Processing", className: "bg-amber-50 text-amber-700" },
  shipping: { label: "Shipping", className: "bg-sky-50 text-sky-700" },
  delivered: { label: "Delivered", className: "bg-emerald-50 text-emerald-700" },
  canceled: { label: "Canceled", className: "bg-stone-100 text-stone-600" },
};

export const ORDER_TABS: { id: CustomerOrderStatus | "all"; label: string }[] = [
  { id: "all", label: "All" },
  { id: "unpaid", label: "Unpaid" },
  { id: "processing", label: "Processing" },
  { id: "shipping", label: "Shipping" },
  { id: "delivered", label: "Delivered" },
  { id: "canceled", label: "Canceled" },
];

export const isOrderTab = (s: string | null): s is CustomerOrderStatus | "all" => ORDER_TABS.some((t) => t.id === s);

/** The delivery flow shown as a timeline (pickup orders say "Ready for pickup" instead of "Out for delivery"). */
export const FLOW: OrderStatus[] = ["ordered", "confirmed", "packed", "in_transit", "delivered"];
export function stepLabel(s: OrderStatus, pickup = false): string {
  return {
    ordered: "Order placed",
    confirmed: "Confirmed",
    packed: "Packed",
    in_transit: pickup ? "Ready for pickup" : "Out for delivery",
    delivered: pickup ? "Collected" : "Delivered",
    canceled: "Canceled",
  }[s];
}

export interface TimelineStep {
  status: OrderStatus;
  done: boolean;
  current: boolean;
  at: string | null;
  note?: string | null;
}

/** Steps for the status timeline; a canceled order ends with a canceled step after what had happened. */
export function statusTimeline(o: Pick<Order, "status" | "history">): TimelineStep[] {
  const hist = o.history ?? [];
  const at = (s: OrderStatus) => [...hist].reverse().find((h) => h.status === s) ?? null;
  if (o.status === "canceled") {
    const reached = FLOW.filter((s) => at(s));
    const c = at("canceled");
    return [
      ...reached.map((s) => ({ status: s, done: true, current: false, at: at(s)?.at ?? null, note: at(s)?.note })),
      { status: "canceled" as const, done: true, current: true, at: c?.at ?? null, note: c?.note },
    ];
  }
  const idx = FLOW.indexOf(o.status);
  return FLOW.map((s, i) => ({ status: s, done: i <= idx, current: i === idx, at: at(s)?.at ?? null, note: at(s)?.note }));
}

export const CANCEL_REASONS = ["Ordered by mistake", "Want to change items or size", "Delivery time doesn't suit me", "Found a better price", "Other"] as const;

export const CLAIM_WINDOW_DAYS = 3;

export function deliveredAt(o: Pick<Order, "history">): string | null {
  return [...(o.history ?? [])].reverse().find((h) => h.status === "delivered")?.at ?? null;
}

/** Last moment a problem can be reported (3 days after delivery), or null if not delivered. */
export function claimDeadline(o: Pick<Order, "status" | "history">): Date | null {
  if (o.status !== "delivered") return null;
  const at = deliveredAt(o);
  return at ? new Date(new Date(at).getTime() + CLAIM_WINDOW_DAYS * 864e5) : null;
}

export function canReportProblem(o: Pick<Order, "status" | "history">, now = Date.now()): boolean {
  const d = claimDeadline(o);
  return !!d && now <= d.getTime();
}

export function paymentMethodText(o: Pick<Order, "paymentMethod" | "payment">): string {
  const pm = o.paymentMethod;
  if (!pm) return o.payment.method || "Online payment (iPay88)";
  const wallets: Record<string, string> = { tng: "Touch 'n Go eWallet", grabpay: "GrabPay", shopeepay: "ShopeePay", boost: "Boost" };
  switch (pm.type) {
    case "fpx":
      return `FPX online banking${pm.bank ? ` · ${pm.bank}` : ""}`;
    case "card":
      return `Card${pm.card ? ` ${pm.card}` : ""}`;
    case "ewallet":
      return (pm.wallet && wallets[pm.wallet]) || "E-wallet";
    default:
      return "Cash on delivery";
  }
}

export const PAYMENT_STATUS: Record<Order["payment"]["status"], string> = {
  unpaid: "Unpaid",
  pending: "Payment pending",
  paid: "Paid",
  cod_due: "Pay the driver",
  failed: "Payment failed",
  refunded: "Refunded",
  partially_refunded: "Partly refunded",
};
