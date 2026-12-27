import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { api, type CallOptions } from "@/api/client";
import type { EndpointKey } from "@/api/endpoints";
import type { Cart, Promo, Substitution } from "@/api/types";
import { locationStore } from "@/features/delivery/location-store";
import type { AddToCartInput, ApplyPromoResult, CartLinePatch } from "./types";

/*
 * Cart hooks. The cart lives on the server (dm-cart-app-service): guests are identified by X-Cart-Id, which the HTTP client
 * stores automatically from the first response; customers use their account cart. Every call sends the shopper's
 * postcode so totals (free-delivery progress) match their zone, and every mutation writes the returned cart into
 * the cache.
 */
export const cartKeys = {
  all: ["cart"] as const,
  current: () => ["cart", "current"] as const,
  /** totals for a delivery method + postcode (checkout summary) */
  quote: (postcode: string, method: string) => ["cart", "quote", postcode, method] as const,
  promos: () => ["cart", "promos"] as const,
};

/** Postcode of the shopper's area; with it, totals include the standard delivery fee for that zone. */
const withPostcode = (opts: CallOptions = {}): CallOptions => {
  const postcode = locationStore.get()?.postcode;
  return { ...opts, query: { postcode, method: postcode ? "standard" : undefined, ...opts.query } };
};
const cartCall = <T = Cart>(key: EndpointKey, opts?: CallOptions) => api<T>(key, withPostcode(opts));

/** Writes a fresh cart into the cache and refreshes the checkout quotes. */
export function setCart(qc: QueryClient, cart: Cart) {
  qc.setQueryData(cartKeys.current(), cart);
  void qc.invalidateQueries({ queryKey: ["cart", "quote"] });
}

/** Contract: the shopper's cart. */
export function useCart() {
  return useQuery({
    queryKey: cartKeys.current(),
    queryFn: ({ signal }) => cartCall("cart.get", { signal }),
    staleTime: 15_000,
  });
}

/** Number of items (sum of quantities) for the header badge. */
export function useCartCount(): number {
  const { data } = useCart();
  return data?.lines.reduce((n, l) => n + l.qty, 0) ?? 0;
}

/** Cart totals for a delivery method and postcode (checkout summary). */
export function useCartQuote(postcode: string | null | undefined, method: string | null | undefined, enabled = true) {
  return useQuery({
    queryKey: cartKeys.quote(postcode ?? "", method ?? ""),
    queryFn: ({ signal }) => api<Cart>("cart.get", { query: { postcode: postcode || undefined, method: method || undefined }, signal }),
    enabled,
    staleTime: 10_000,
    placeholderData: (prev) => prev,
  });
}

/** Contract: add a product variant (with cut and add-ons) to the cart. */
export function useAddToCart() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: AddToCartInput) => cartCall("cart.addItem", { body: { ...input, qty: input.qty ?? 1 } }),
    onSuccess: (cart) => setCart(qc, cart),
  });
}

/** Change a line's quantity (optimistic), size, cut or add-ons. qty 0 removes it. */
export function useUpdateCartLine() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ key, ...patch }: CartLinePatch) => cartCall("cart.updateItem", { params: { key }, body: patch }),
    onMutate: async ({ key, qty }) => {
      if (qty == null) return undefined;
      await qc.cancelQueries({ queryKey: cartKeys.current() });
      const prev = qc.getQueryData<Cart>(cartKeys.current());
      if (prev) {
        qc.setQueryData<Cart>(cartKeys.current(), {
          ...prev,
          lines: prev.lines.filter((l) => l.key !== key || qty > 0).map((l) => (l.key === key ? { ...l, qty, lineTotal: Math.round(l.unitPrice * qty * 100) / 100 } : l)),
        });
      }
      return { prev };
    },
    onError: (_e, _v, ctx) => {
      if (ctx?.prev) qc.setQueryData(cartKeys.current(), ctx.prev);
    },
    onSuccess: (cart) => setCart(qc, cart),
  });
}

export function useRemoveCartLine() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (key: string) => cartCall("cart.removeItem", { params: { key } }),
    onSuccess: (cart) => setCart(qc, cart),
  });
}

/** Tick / untick lines (only ticked lines are totalled and checked out). */
export function useSelectCartLines() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: { keys?: string[]; selected: boolean; all?: boolean }) => cartCall("cart.selectItems", { body: input }),
    onMutate: async ({ keys, selected, all }) => {
      await qc.cancelQueries({ queryKey: cartKeys.current() });
      const prev = qc.getQueryData<Cart>(cartKeys.current());
      if (prev) qc.setQueryData<Cart>(cartKeys.current(), { ...prev, lines: prev.lines.map((l) => (all || keys?.includes(l.key) ? { ...l, selected } : l)) });
      return { prev };
    },
    onError: (_e, _v, ctx) => {
      if (ctx?.prev) qc.setQueryData(cartKeys.current(), ctx.prev);
    },
    onSuccess: (cart) => setCart(qc, cart),
  });
}

export function useClearCart() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => cartCall("cart.clear"),
    onSuccess: (cart) => setCart(qc, cart),
  });
}

export function useSetLineSubstitution() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ key, substitution }: { key: string; substitution: Substitution }) => cartCall("cart.substitution", { params: { key }, body: { substitution } }),
    onSuccess: (cart) => setCart(qc, cart),
  });
}

export function useSetSubstitutionDefault() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (substitution: Substitution) => cartCall<{ substitutionDefault: Substitution; cart?: Cart }>("cart.subDefault", { body: { substitution } }),
    onSuccess: (res) => {
      if (res.cart) setCart(qc, res.cart);
      else {
        qc.setQueryData<Cart>(cartKeys.current(), (c) => (c ? { ...c, substitutionDefault: res.substitutionDefault } : c));
      }
    },
  });
}

/** Available promo codes for this shopper (promos.list). */
export function usePromos(enabled = true) {
  return useQuery({
    queryKey: cartKeys.promos(),
    queryFn: async ({ signal }) => {
      const data = await api<Promo[] | unknown>("promos.list", { signal });
      return Array.isArray(data) ? (data as Promo[]) : [];
    },
    enabled,
    staleTime: 30_000,
  });
}

/** Apply a promo code. Errors (PROMO_EXPIRED, PROMO_USED_UP, PROMO_MIN_SPEND…) are shown by the form. */
export function useApplyPromo() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (code: string) => cartCall<ApplyPromoResult>("promos.apply", { body: { code: code.trim().toUpperCase() } }),
    meta: { silent: true },
    onSuccess: (res) => {
      setCart(qc, res.cart);
      void qc.invalidateQueries({ queryKey: cartKeys.promos() });
    },
  });
}

export function useRemovePromo() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => cartCall("promos.remove"),
    onSuccess: (cart) => setCart(qc, cart),
  });
}
