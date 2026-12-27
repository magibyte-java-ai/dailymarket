/* Order record → API Order view, shared by the checkout, payment and tracking mocks. */
import type { Order } from "@/api/types";
import type { OrderRecord } from "../shared";

export function statusLabel(o: Pick<Order, "status" | "fulfilment">): string {
  const pickup = o.fulfilment?.type === "pickup";
  return {
    ordered: "Order placed",
    confirmed: "Confirmed",
    packed: "Packed",
    in_transit: pickup ? "Ready for pickup" : "Out for delivery",
    delivered: pickup ? "Collected" : "Delivered",
    canceled: "Canceled",
  }[o.status];
}

export function customerStatus(o: Pick<Order, "status" | "payment">): NonNullable<Order["customerStatus"]> {
  if (o.status === "canceled") return "canceled";
  if (o.status === "delivered") return "delivered";
  if (o.status === "in_transit") return "shipping";
  if (["unpaid", "pending", "failed"].includes(o.payment.status)) return "unpaid";
  return "processing";
}

/** Order view with the derived labels refreshed (internal fields stripped). */
export function orderView(o: OrderRecord): Order {
  const { customerId: _c, cartId: _cart, paymentRef: _ref, ...rest } = o;
  return { ...rest, statusLabel: statusLabel(o), customerStatus: customerStatus(o), canCancel: o.status === "ordered" || o.status === "confirmed" };
}

/** Still needs the iPay88 step? */
export const nextStep = (o: Pick<Order, "payment">): "pay" | "done" => (["unpaid", "pending", "failed"].includes(o.payment.status) ? "pay" : "done");
