import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/api/client";
import type { Order, PaymentType } from "@/api/types";
import { checkoutKeys, rememberOrder } from "@/features/checkout/api";
import type { PaymentMethods, PaymentUpdateResult, StartPaymentResult } from "./types";

export const paymentKeys = {
  all: ["payment"] as const,
  methods: (total: number, fulfilment: string) => ["payment", "methods", total, fulfilment] as const,
};

export function usePaymentMethods(total: number | undefined, fulfilment: "delivery" | "pickup") {
  return useQuery({
    queryKey: paymentKeys.methods(total ?? 0, fulfilment),
    queryFn: ({ signal }) => api<PaymentMethods>("payments.methods", { query: { total: total ?? 0, fulfilment }, signal }),
    placeholderData: (prev) => prev,
    staleTime: 60_000,
  });
}

export interface StartPaymentInput {
  orderId: string;
  method?: PaymentType;
  bank?: string;
  wallet?: string;
  cardId?: string;
}

/** payments.start: { url, formFields } for iPay88, or { status: "cod_due" } (no gateway). */
export function useStartPayment() {
  return useMutation({
    mutationFn: ({ input, idempotencyKey }: { input: StartPaymentInput; idempotencyKey: string }) =>
      api<StartPaymentResult>("payments.start", { body: input, idempotencyKey }),
    meta: { silent: true },
  });
}

/** payments.update with the gateway's response (status, transaction id, signature). */
export function useUpdatePayment() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ orderId, ...body }: { orderId: string; status: "paid" | "failed"; transactionId?: string; signature?: string; paymentId?: string; amount?: string; errDesc?: string }) =>
      api<PaymentUpdateResult>("payments.update", { params: { id: orderId }, body }),
    meta: { silent: true },
    onSuccess: (res) => {
      if (res.order) {
        rememberOrder(res.order);
        qc.setQueryData<Order>(checkoutKeys.order(res.order.id), res.order);
      }
      void qc.invalidateQueries({ queryKey: ["account"] });
    },
  });
}
