/* Catalogue queries: categories, product lists, product detail, search, banners, promotions, stock alerts. */
import { keepPreviousData, queryOptions, useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useCallback } from "react";
import { api, apiPage, type Paged, type Query } from "@/api/client";
import type { Banner, Category, Promo, ProductSummary } from "@/api/types";
import type { SortId } from "./lib";
import type { AutoPromotion, ProductDetail, ProductListParams, Suggestions } from "./types";

const FIVE_MIN = 5 * 60_000;

export const catalogKeys = {
  all: ["catalog"] as const,
  categories: () => [...catalogKeys.all, "categories"] as const,
  productLists: () => [...catalogKeys.all, "products"] as const,
  products: (params: ProductListParams) => [...catalogKeys.productLists(), params] as const,
  productsInfinite: (params: ProductListParams) => [...catalogKeys.productLists(), "infinite", params] as const,
  product: (slug: string) => [...catalogKeys.all, "product", slug] as const,
  search: (q: string, sort?: SortId) => [...catalogKeys.all, "search", q, sort ?? null] as const,
  suggestions: (q: string) => [...catalogKeys.all, "suggestions", q] as const,
  banners: () => [...catalogKeys.all, "banners"] as const,
  promotions: () => [...catalogKeys.all, "promotions"] as const,
  promoCodes: () => [...catalogKeys.all, "promo-codes"] as const,
};

function toQuery(p: ProductListParams): Query {
  return {
    category: p.category,
    subcategory: p.subcategory,
    sort: p.sort && p.sort !== "best" ? p.sort : undefined,
    deals: p.deals ? true : undefined,
    inStock: p.inStock ? true : undefined,
    ids: p.ids?.length ? p.ids.join(",") : undefined,
    exclude: p.exclude,
    page: p.page,
    pageSize: p.pageSize,
  };
}

// ---------------------------------------------------------------- categories
export function useCategories() {
  return useQuery({
    queryKey: catalogKeys.categories(),
    queryFn: ({ signal }) => api<Category[]>("catalog.categories", { signal }),
    staleTime: FIVE_MIN,
  });
}

// ---------------------------------------------------------------- product lists
/** One page of products (carousels, grids). */
export function useProducts(params: ProductListParams = {}, opts: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: catalogKeys.products(params),
    queryFn: ({ signal }) => apiPage<ProductSummary>("catalog.products", { query: toQuery(params), signal }),
    placeholderData: keepPreviousData,
    enabled: opts.enabled ?? true,
  });
}

const nextPage = (last: Paged<unknown>) => (last.meta.page * last.meta.pageSize < last.meta.total ? last.meta.page + 1 : undefined);

/** Product listing with "load more" / infinite scroll. */
export function useInfiniteProducts(params: Omit<ProductListParams, "page">) {
  return useInfiniteQuery({
    queryKey: catalogKeys.productsInfinite(params),
    queryFn: ({ pageParam, signal }) => apiPage<ProductSummary>("catalog.products", { query: toQuery({ ...params, page: pageParam }), signal }),
    initialPageParam: 1,
    getNextPageParam: nextPage,
  });
}

// ---------------------------------------------------------------- product detail
export const productQueryOptions = (slug: string) =>
  queryOptions({
    queryKey: catalogKeys.product(slug),
    queryFn: ({ signal }) => api<ProductDetail>("catalog.product", { params: { id: slug }, signal }),
    staleTime: 60_000,
  });

export function useProduct(slug: string | undefined) {
  return useQuery({ ...productQueryOptions(slug ?? ""), enabled: !!slug });
}

/** Warms the product page (card hover / focus). */
export function usePrefetchProduct() {
  const qc = useQueryClient();
  return useCallback((slug: string) => void qc.prefetchQuery(productQueryOptions(slug)), [qc]);
}

/** Loads a product (from cache when fresh), e.g. to quick-add its default size from a card. */
export function useFetchProduct() {
  const qc = useQueryClient();
  return useCallback((slug: string) => qc.fetchQuery(productQueryOptions(slug)), [qc]);
}

/**
 * Home "Order Again" row: products from the customer's recent orders (prototype: every product they bought,
 * newest order first). Reads the last orders' lines, then loads those products.
 */
export function useOrderAgainProducts(enabled: boolean) {
  return useQuery({
    queryKey: [...catalogKeys.all, "order-again"] as const,
    queryFn: async ({ signal }) => {
      const orders = await apiPage<{ id: string }>("orders.mine", { query: { page: 1, pageSize: 5 }, signal });
      const details = await Promise.all(
        orders.items.map((o) => api<{ items: { productId: string }[] }>("orders.get", { params: { id: o.id }, signal }).catch(() => ({ items: [] }))),
      );
      const ids = [...new Set(details.flatMap((d) => d.items.map((i) => i.productId)).filter(Boolean))].slice(0, 20);
      if (!ids.length) return [];
      const page = await apiPage<ProductSummary>("catalog.products", { query: toQuery({ ids, pageSize: ids.length }), signal });
      return page.items;
    },
    enabled,
    staleTime: FIVE_MIN,
    meta: { silent: true },
  });
}

// ---------------------------------------------------------------- search
export function useSearchResults(q: string, sort?: SortId, pageSize = 20) {
  return useInfiniteQuery({
    queryKey: catalogKeys.search(q, sort),
    queryFn: ({ pageParam, signal }) =>
      apiPage<ProductSummary>("catalog.search", { query: { q, sort: sort && sort !== "best" ? sort : undefined, page: pageParam, pageSize }, signal }),
    initialPageParam: 1,
    getNextPageParam: nextPage,
    enabled: q.trim().length > 0,
  });
}

export function useSuggestions(q: string, enabled = true) {
  return useQuery({
    queryKey: catalogKeys.suggestions(q),
    queryFn: ({ signal }) => api<Suggestions>("catalog.suggestions", { query: { q }, signal }),
    staleTime: FIVE_MIN,
    placeholderData: keepPreviousData,
    enabled,
    meta: { silent: true },
  });
}

// ---------------------------------------------------------------- banners & promotions
export function useBanners() {
  return useQuery({
    queryKey: catalogKeys.banners(),
    queryFn: ({ signal }) => api<Banner[]>("catalog.banners", { signal }),
    staleTime: FIVE_MIN,
  });
}

/** Automatic promotions (no code needed), used for card badges and the deals page. */
export function useAutoPromotions() {
  return useQuery({
    queryKey: catalogKeys.promotions(),
    queryFn: ({ signal }) => api<AutoPromotion[]>("catalog.promotions", { signal }),
    staleTime: FIVE_MIN,
    meta: { silent: true },
  });
}

/** Promo codes with the shopper's remaining uses. */
export function usePromoCodes() {
  return useQuery({
    queryKey: catalogKeys.promoCodes(),
    queryFn: ({ signal }) => api<Promo[]>("promos.list", { signal }),
  });
}

// ---------------------------------------------------------------- back-in-stock alerts
export function useStockAlert(productId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (subscribe: boolean) => {
      if (subscribe) await api("stock.notify", { params: { id: productId }, body: { channels: ["email", "push"] } });
      else await api("stock.unnotify", { params: { id: productId } });
      return subscribe;
    },
    onSuccess: (subscribed) => {
      qc.setQueryData<ProductDetail>(catalogKeys.product(productId), (p) => (p ? { ...p, stockAlert: subscribed } : p));
    },
  });
}
