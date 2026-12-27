/* TanStack Query hooks for My Account (profile, addresses, orders, rewards, notifications, claims, privacy).
 * Contract for other areas: useMe(), useAddresses(), useSaveAddress() (checkout uses useAddresses). */
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, apiPage, type Paged } from "@/api/client";
import type { Address, AddressInput, CustomerOrderStatus, Order, OrderItem, Promo, User } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import { useAddToCart } from "@/features/cart/api";
import { useFetchProduct } from "@/features/catalog/api";
import { canBuy } from "@/features/catalog/lib";
import type {
  AppNotification, CancelResult, Claim, ClaimInput, Consents, CookieChoice, DataExport, EInvoiceProfile, FileLink, Me, MeUpdate,
  NotificationPrefs, OrderListItem, Points, Referral, ReferralInvite, ReorderResult, SavedCard, Wallet,
} from "./types";

export const accountKeys = {
  all: ["account"] as const,
  me: () => [...accountKeys.all, "me"] as const,
  addresses: () => [...accountKeys.all, "addresses"] as const,
  orders: () => [...accountKeys.all, "orders"] as const,
  orderList: (p: { status?: string; page: number }) => [...accountKeys.orders(), "list", p] as const,
  order: (id: string) => [...accountKeys.orders(), "detail", id] as const,
  wallet: () => [...accountKeys.all, "wallet"] as const,
  points: () => [...accountKeys.all, "points"] as const,
  referral: () => [...accountKeys.all, "referral"] as const,
  notifications: () => [...accountKeys.all, "notifications"] as const,
  notificationList: (p: { page: number; unread?: boolean }) => [...accountKeys.notifications(), p] as const,
  claims: () => [...accountKeys.all, "claims"] as const,
  cards: () => [...accountKeys.all, "cards"] as const,
  dataExport: () => [...accountKeys.all, "export"] as const,
};

/** Same key as the cart area's cartKeys.all: a reorder changes the cart. */
const CART_KEY = ["cart"] as const;

// ---------------------------------------------------------------- profile
export function useMe() {
  const { isLoggedIn, isAdmin } = useAuth();
  return useQuery({ queryKey: accountKeys.me(), queryFn: () => api<Me>("account.me"), enabled: isLoggedIn && !isAdmin });
}

export function useUpdateMe() {
  const qc = useQueryClient();
  const { updateUser } = useAuth();
  return useMutation({
    mutationFn: (body: MeUpdate) => api<User>("account.update", { body }),
    meta: { silent: true },
    onSuccess: (user) => {
      updateUser({ name: user.name, email: user.email, phone: user.phone, lang: user.lang });
      qc.setQueryData<Me>(accountKeys.me(), (old) => (old ? { ...old, ...user } : old));
    },
  });
}

export function useSaveConsents() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: Consents) => api<Consents>("account.consents", { body }),
    onSuccess: (consents) => qc.setQueryData<Me>(accountKeys.me(), (old) => (old ? { ...old, consents } : old)),
  });
}

export function useSaveEinvoiceProfile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: EInvoiceProfile) => api<EInvoiceProfile>("account.einvoiceProfile", { body }),
    meta: { silent: true },
    onSuccess: (einvoiceProfile) => qc.setQueryData<Me>(accountKeys.me(), (old) => (old ? { ...old, einvoiceProfile } : old)),
  });
}

/** PDPA cookie choice. Works for guests (the choice is also kept in the browser by the banner). */
export function useSaveCookies() {
  return useMutation({
    mutationFn: (body: Omit<CookieChoice, "at">) => api<CookieChoice & { saved: boolean }>("account.cookies", { body }),
    meta: { silent: true },
  });
}

// ---------------------------------------------------------------- addresses
export function useAddresses() {
  const { isLoggedIn, isAdmin } = useAuth();
  return useQuery({ queryKey: accountKeys.addresses(), queryFn: () => api<Address[]>("account.addresses"), enabled: isLoggedIn && !isAdmin });
}

/** Add (no id) or edit an address; `preferred: true` makes it the preferred one. */
export function useSaveAddress() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, ...body }: AddressInput & { id?: string | null }) => api<Address>("account.saveAddress", { params: { id: id || "new" }, body }),
    meta: { silent: true },
    onSuccess: (saved) => {
      qc.setQueryData<Address[]>(accountKeys.addresses(), (old) => {
        if (!old) return old;
        const list = old.some((a) => a.id === saved.id) ? old.map((a) => (a.id === saved.id ? saved : a)) : [...old, saved];
        return saved.preferred ? list.map((a) => ({ ...a, preferred: a.id === saved.id })) : list;
      });
      void qc.invalidateQueries({ queryKey: accountKeys.addresses() });
      void qc.invalidateQueries({ queryKey: accountKeys.me() });
    },
  });
}

export function useDeleteAddress() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<{ deleted: string; preferredAddressId: string | null }>("account.deleteAddress", { params: { id } }),
    onSuccess: (r) => {
      qc.setQueryData<Address[]>(accountKeys.addresses(), (old) =>
        old?.filter((a) => a.id !== r.deleted).map((a) => ({ ...a, preferred: a.id === r.preferredAddressId })),
      );
      void qc.invalidateQueries({ queryKey: accountKeys.me() });
    },
  });
}

// ---------------------------------------------------------------- orders
export interface OrderListPage extends Paged<OrderListItem> {
  counts?: Partial<Record<CustomerOrderStatus | "all", number>>;
}

export function useMyOrders({ status, page = 1, pageSize = 10 }: { status?: CustomerOrderStatus | "all"; page?: number; pageSize?: number } = {}) {
  const s = status === "all" ? undefined : status;
  return useQuery({
    queryKey: accountKeys.orderList({ status: s, page }),
    queryFn: async (): Promise<OrderListPage> => {
      const res = await apiPage<OrderListItem>("orders.mine", { query: { status: s, page, pageSize } });
      return { ...res, counts: (res.meta as { counts?: OrderListPage["counts"] }).counts };
    },
    placeholderData: keepPreviousData,
    staleTime: 15_000,
  });
}

export function useOrder(id: string | undefined) {
  return useQuery({
    queryKey: accountKeys.order(id ?? ""),
    queryFn: () => api<Order>("orders.get", { params: { id: id! } }),
    enabled: !!id,
    staleTime: 10_000,
  });
}

export function useCancelOrder(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { reason: string; note?: string }) => api<CancelResult>("orders.cancel", { params: { id }, body, idempotencyKey: true }),
    meta: { silent: true },
    onSuccess: (r) => {
      qc.setQueryData(accountKeys.order(id), r.order);
      void qc.invalidateQueries({ queryKey: accountKeys.orders() });
      void qc.invalidateQueries({ queryKey: accountKeys.wallet() });
      void qc.invalidateQueries({ queryKey: accountKeys.points() });
      void qc.invalidateQueries({ queryKey: accountKeys.notifications() });
    },
  });
}

export function useReorder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<ReorderResult>("orders.reorder", { params: { id } }),
    onSuccess: () => void qc.invalidateQueries({ queryKey: CART_KEY }),
  });
}

/**
 * "Order Again" on one order line (prototype reorder-item): the same size (by label, else the first in stock),
 * cut, add-ons and quantity, through the cart area's add-to-cart.
 */
export function useOrderAgainItem() {
  const fetchProduct = useFetchProduct();
  const addToCart = useAddToCart();
  return useMutation({
    mutationFn: async (item: OrderItem) => {
      const p = await fetchProduct(item.productId);
      const v = p.variants.find((x) => x.label === item.variant && canBuy(x)) ?? p.variants.find(canBuy);
      if (!v) throw new Error("Sorry, out of stock.");
      return addToCart.mutateAsync({ productId: p.id, variantId: v.id, qty: item.qty, cut: item.cut ?? null, addons: item.addons ?? [] });
    },
    meta: { silent: true },
  });
}

/** Receipt / tax invoice: returns a short-lived URL to open or print. */
export function useReceipt() {
  return useMutation({ mutationFn: (id: string) => api<FileLink>("orders.receipt", { params: { id }, query: { format: "html" } }) });
}

// ---------------------------------------------------------------- rewards
export const useWallet = () => useQuery({ queryKey: accountKeys.wallet(), queryFn: () => api<Wallet>("wallet.get"), staleTime: 15_000 });
export const usePoints = () => useQuery({ queryKey: accountKeys.points(), queryFn: () => api<Points>("points.get"), staleTime: 15_000 });
export const useReferral = () => useQuery({ queryKey: accountKeys.referral(), queryFn: () => api<Referral>("referral.get") });

/** Promo codes with this shopper's usage (My Rewards › Promo codes). */
export const useMyPromos = () => useQuery({ queryKey: [...accountKeys.all, "promos"] as const, queryFn: () => api<Promo[]>("promos.list") });

export function useInviteFriend() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (to: string) => api<ReferralInvite>("referral.invite", { body: { to } }),
    meta: { silent: true },
    onSuccess: (invite) => qc.setQueryData<Referral>(accountKeys.referral(), (old) => (old ? { ...old, invites: [invite, ...old.invites] } : old)),
  });
}

export function useRedeemReferral() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (code: string) => api<{ wallet: { balance: number }; message: string }>("referral.redeem", { body: { code }, idempotencyKey: true }),
    meta: { silent: true },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: accountKeys.referral() });
      void qc.invalidateQueries({ queryKey: accountKeys.wallet() });
      void qc.invalidateQueries({ queryKey: accountKeys.notifications() });
    },
  });
}

// ---------------------------------------------------------------- notifications
export interface NotificationPage extends Paged<AppNotification> {
  unread: number;
}

export function useNotifications({ page = 1, unread = false }: { page?: number; unread?: boolean } = {}) {
  return useQuery({
    queryKey: accountKeys.notificationList({ page, unread }),
    queryFn: async (): Promise<NotificationPage> => {
      const res = await apiPage<AppNotification>("notifications.list", { query: { page, pageSize: 10, unread: unread || undefined } });
      return { ...res, unread: (res.meta as { unread?: number }).unread ?? 0 };
    },
    placeholderData: keepPreviousData,
    staleTime: 15_000,
  });
}

export function useMarkNotificationsRead() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { ids?: string[]; all?: boolean }) => api<{ unread: number }>("notifications.read", { body }),
    onSuccess: () => void qc.invalidateQueries({ queryKey: accountKeys.notifications() }),
  });
}

export function useSaveNotificationPrefs() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (prefs: NotificationPrefs) => api<{ saved: boolean }>("notifications.prefs", { body: prefs }),
    onSuccess: (_r, prefs) => qc.setQueryData<Me>(accountKeys.me(), (old) => (old ? { ...old, notificationPrefs: prefs } : old)),
  });
}

// ---------------------------------------------------------------- claims
export function useClaims() {
  return useQuery({ queryKey: accountKeys.claims(), queryFn: () => api<Claim[]>("claims.mine"), staleTime: 15_000 });
}

export function useUploadClaimPhoto() {
  return useMutation({
    mutationFn: (file: Blob) => {
      const form = new FormData();
      form.append("file", file, file instanceof File ? file.name : "photo.jpg");
      return api<{ url: string }>("claims.uploadPhoto", { body: form });
    },
  });
}

export function useCreateClaim(orderId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: ClaimInput) => api<Claim>("claims.create", { params: { id: orderId }, body, idempotencyKey: true }),
    meta: { silent: true },
    onSuccess: (claim) => {
      qc.setQueryData<Claim[]>(accountKeys.claims(), (old) => (old ? [claim, ...old] : old));
      void qc.invalidateQueries({ queryKey: accountKeys.claims() });
      void qc.invalidateQueries({ queryKey: accountKeys.notifications() });
    },
  });
}

// ---------------------------------------------------------------- privacy
export const useCards = () => useQuery({ queryKey: accountKeys.cards(), queryFn: () => api<SavedCard[]>("account.cards") });

export function useRemoveCard() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>("account.removeCard", { params: { id } }),
    onSuccess: () => void qc.invalidateQueries({ queryKey: accountKeys.cards() }),
  });
}

/** PDPA data export: the first call starts it; poll while it is "processing". Only runs once `requested`. */
export function useDataExport(requested: boolean) {
  return useQuery({
    queryKey: accountKeys.dataExport(),
    queryFn: () => api<DataExport>("account.export"),
    enabled: requested,
    staleTime: 0,
    gcTime: 0,
    refetchInterval: (q) => (q.state.data?.status === "processing" ? 2000 : false),
  });
}

export function useDeleteAccount() {
  return useMutation({
    mutationFn: (body: { reason: string; password?: string }) => api<{ deleted: boolean; ordersAnonymised: number }>("account.delete", { body }),
    meta: { silent: true },
  });
}
