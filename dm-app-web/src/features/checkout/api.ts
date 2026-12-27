import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/api/client";
import { isApiError } from "@/api/errors";
import type { Cart, Fulfilment, Order, Totals } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import { cartKeys, setCart } from "@/features/cart/api";
import type { PlaceOrderBody, PlaceOrderResult, RewardsResult } from "./types";

export const checkoutKeys = {
  all: ["checkout"] as const,
  order: (id: string) => ["checkout", "order", id] as const,
};

// ---------------------------------------------------------------- placed-order snapshot
/* Guests can't call orders.get, so the order returned by orders.create / payments.update is kept for the
 * confirmation page in sessionStorage (this tab only). */
const SNAP_KEY = "dm.placedOrders";
function readSnaps(): Record<string, Order> {
  try {
    return JSON.parse(sessionStorage.getItem(SNAP_KEY) ?? "{}") as Record<string, Order>;
  } catch {
    return {};
  }
}
export function rememberOrder(order: Order) {
  try {
    const all = readSnaps();
    all[order.id] = order;
    sessionStorage.setItem(SNAP_KEY, JSON.stringify(all));
  } catch {
    /* storage blocked */
  }
}
export const snapshotOf = (id: string): Order | null => readSnaps()[id] ?? null;

/** The order for the confirmation page: orders.get for customers, else the snapshot from this tab. */
export function usePlacedOrder(id: string | undefined) {
  const { isLoggedIn, isAdmin } = useAuth();
  return useQuery({
    queryKey: checkoutKeys.order(id ?? ""),
    enabled: !!id,
    queryFn: async () => {
      if (isLoggedIn && !isAdmin) {
        try {
          const o = await api<Order>("orders.get", { params: { id: id! } });
          if (o && typeof o === "object" && "id" in o) return o;
        } catch (e) {
          if (!snapshotOf(id!)) throw e;
        }
      }
      const snap = snapshotOf(id!);
      if (!snap) throw new Error("We couldn't find that order in this browser. Track it with your order number and e-mail.");
      return snap;
    },
    retry: false,
  });
}

// ---------------------------------------------------------------- mutations
export function useValidateCheckout() {
  return useMutation({
    mutationFn: (body: Omit<PlaceOrderBody, "payment" | "consent">) =>
      api<{ valid: boolean; cart: Cart; fulfilment: Fulfilment; totals: Totals; warnings?: string[] }>("checkout.validate", { body }),
    meta: { silent: true },
  });
}

/** Place the order. Pass the same idempotency key when retrying the same attempt. */
export function useCreateOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: PlaceOrderBody; idempotencyKey: string }) =>
      api<PlaceOrderResult>("orders.create", { body: { ...body, idempotencyKey }, idempotencyKey }),
    meta: { silent: true },
    onSuccess: (res) => {
      rememberOrder(res.order);
      qc.setQueryData(checkoutKeys.order(res.order.id), res.order);
      void qc.invalidateQueries({ queryKey: cartKeys.all });
      void qc.invalidateQueries({ queryKey: ["account"] });
    },
    onError: (e) => {
      if (isApiError(e) && ["PRICE_CHANGED", "OUT_OF_STOCK"].includes(e.reason)) void qc.invalidateQueries({ queryKey: cartKeys.all });
    },
  });
}

/** Use points / wallet credit (customers). */
export function useApplyRewards() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { usePoints?: boolean; useWallet?: boolean }) => api<RewardsResult>("checkout.applyRewards", { body }),
    onSuccess: (res) => {
      if (res.cart) setCart(qc, res.cart);
      else void qc.invalidateQueries({ queryKey: cartKeys.all });
    },
  });
}
