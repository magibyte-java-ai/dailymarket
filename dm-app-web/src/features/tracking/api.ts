import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, apiPage } from "@/api/client";
import type { Order, OrderSummary } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import type { TrackingInfo } from "./types";

export const trackingKeys = {
  all: ["tracking"] as const,
  order: (id: string, contact: string) => ["tracking", id, contact] as const,
  active: () => ["tracking", "active"] as const,
};

/** orders.track: owners (account or the guest cart that ordered) can omit the contact; others need e-mail or mobile. */
export function useTracking(orderId: string | null | undefined, contact = "") {
  const id = (orderId ?? "").trim().toUpperCase();
  return useQuery({
    queryKey: trackingKeys.order(id, contact),
    queryFn: ({ signal }) => api<TrackingInfo>("orders.track", { params: { id }, query: { contact: contact || undefined }, signal }),
    enabled: !!id,
    retry: false,
    meta: { silent: true },
    // live position while out for delivery
    refetchInterval: (q) => (q.state.data?.live ? 30_000 : false),
  });
}

/** "Your orders on the way": the customer's orders that are not delivered or canceled. */
export function useActiveOrders() {
  const { isLoggedIn, isAdmin } = useAuth();
  return useQuery({
    queryKey: trackingKeys.active(),
    queryFn: async ({ signal }) => {
      const page = await apiPage<OrderSummary>("orders.mine", { query: { pageSize: 50 }, signal });
      return page.items.filter((o) => !["delivered", "canceled"].includes(o.status));
    },
    enabled: isLoggedIn && !isAdmin,
    staleTime: 30_000,
    meta: { silent: true },
  });
}

/** Cancel before packing, with a reason (orders.cancel). */
export function useCancelTrackedOrder(orderId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (reason: string) => api<{ order?: Order; message?: string }>("orders.cancel", { params: { id: orderId }, body: { reason }, idempotencyKey: true }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: trackingKeys.all });
      void qc.invalidateQueries({ queryKey: ["account"] });
    },
  });
}
