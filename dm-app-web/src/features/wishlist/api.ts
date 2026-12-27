/*
 * Wishlist: the saved products and the heart toggle.
 * Like the prototype, anyone can save items: customers' wishlists live on the server (wishlist.get / toggle);
 * guests' are kept on this device and moved to the account when they log in.
 */
import { useEffect, useSyncExternalStore } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/api/client";
import type { ProductSummary } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import { storage } from "@/lib/storage";

export const wishlistKeys = {
  all: ["wishlist"] as const,
  list: () => [...wishlistKeys.all, "list"] as const,
};

// ---------------------------------------------------------------- guest wishlist (this device)
const GUEST_KEY = "dm.wishlist.guest";
const listeners = new Set<() => void>();
let guestCache: ProductSummary[] = storage.get<ProductSummary[]>(GUEST_KEY, []);

function setGuest(next: ProductSummary[]) {
  guestCache = next;
  if (next.length) storage.set(GUEST_KEY, next);
  else storage.remove(GUEST_KEY);
  listeners.forEach((l) => l());
}

/** Device wishlist used while logged out (oldest first, like the prototype). */
export const guestWishlist = {
  get: () => guestCache,
  toggle(product: ProductSummary, saved: boolean) {
    const rest = guestCache.filter((p) => p.id !== product.id);
    setGuest(saved ? [...rest, product] : rest);
  },
  clear: () => setGuest([]),
  subscribe(l: () => void) {
    listeners.add(l);
    return () => void listeners.delete(l);
  },
};

const useGuestWishlist = () => useSyncExternalStore(guestWishlist.subscribe, guestWishlist.get, guestWishlist.get);

/** Customers (not staff) keep their wishlist on the server. */
function useIsCustomer() {
  const { isLoggedIn, isAdmin } = useAuth();
  return isLoggedIn && !isAdmin;
}

let merging = false;

export interface WishlistState {
  data: ProductSummary[] | undefined;
  isPending: boolean;
  isError: boolean;
  error: unknown;
  refetch: () => unknown;
}

/** Saved products in the order they were saved. Guests get the device list. */
export function useWishlist(): WishlistState {
  const customer = useIsCustomer();
  const guest = useGuestWishlist();
  const qc = useQueryClient();
  const q = useQuery({
    queryKey: wishlistKeys.list(),
    queryFn: ({ signal }) => api<ProductSummary[]>("wishlist.get", { signal }),
    enabled: customer,
    staleTime: 5 * 60_000,
  });

  // Logged in with items saved as a guest: move them to the account once.
  useEffect(() => {
    if (!customer || !guest.length || merging) return;
    merging = true;
    const items = [...guest];
    void Promise.allSettled(items.map((p) => api("wishlist.toggle", { params: { productId: p.id }, body: { saved: true } })))
      .then(() => {
        guestWishlist.clear();
        return qc.invalidateQueries({ queryKey: wishlistKeys.list() });
      })
      .finally(() => {
        merging = false;
      });
  }, [customer, guest, qc]);

  if (!customer) return { data: guest, isPending: false, isError: false, error: null, refetch: () => undefined };
  return { data: q.data, isPending: q.isPending, isError: q.isError, error: q.error, refetch: q.refetch };
}

/** Is this product saved? (false while loading) */
export function useIsWished(productId: string): boolean {
  const { data } = useWishlist();
  return !!data?.some((p) => p.id === productId);
}

export interface ToggleWishlistVars {
  /** pass the summary so the heart (and the wishlist page) update instantly */
  product: ProductSummary;
  saved: boolean;
}

/** Saves / removes a product: on the server (optimistically) for customers, on this device for guests. */
export function useToggleWishlist() {
  const qc = useQueryClient();
  const customer = useIsCustomer();
  return useMutation({
    mutationFn: async ({ product, saved }: ToggleWishlistVars) => {
      if (!customer) {
        guestWishlist.toggle(product, saved);
        return { productId: product.id, saved };
      }
      return api<{ productId: string; saved: boolean }>("wishlist.toggle", { params: { productId: product.id }, body: { saved } });
    },
    onMutate: async ({ product, saved }) => {
      if (!customer) return { before: undefined };
      await qc.cancelQueries({ queryKey: wishlistKeys.list() });
      const before = qc.getQueryData<ProductSummary[]>(wishlistKeys.list());
      qc.setQueryData<ProductSummary[]>(wishlistKeys.list(), (list = []) =>
        saved ? [...list.filter((p) => p.id !== product.id), product] : list.filter((p) => p.id !== product.id),
      );
      return { before };
    },
    onError: (_e, _v, ctx) => {
      if (ctx?.before) qc.setQueryData(wishlistKeys.list(), ctx.before);
    },
    onSettled: () => {
      if (customer) void qc.invalidateQueries({ queryKey: wishlistKeys.list() });
    },
  });
}
