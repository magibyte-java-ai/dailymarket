/* TanStack Query hooks for Admin › catalogue, marketing, content and settings. The only place this area calls api(). */
import { keepPreviousData, useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { api, apiPage, type Query } from "@/api/client";
import type { Banner, Category, OptionChoice, OptionGroup, PageMeta } from "@/api/types";
import type {
  AdminProduct, AdminProductRow, AdminReview, BannerInput, BulkAction, BulkResult, CategoryInput, ContentPage, CouponAdmin, CouponInput,
  DeliverySettings, FaqItem, ImportRequest, ImportResult, InventoryMeta, InventoryRow, InventoryUpdate, InventoryUpdateResult, MediaUpload,
  ProductInput, PromotionAdmin, PromotionInput, ReviewsMeta,
} from "./types";

export const adminCatalogKeys = {
  all: ["admin", "catalog"] as const,
  products: (q: Query) => ["admin", "catalog", "products", q] as const,
  product: (id: string) => ["admin", "catalog", "product", id] as const,
  categories: () => ["admin", "catalog", "categories"] as const,
  options: () => ["admin", "catalog", "options"] as const,
  inventory: (q: Query) => ["admin", "catalog", "inventory", q] as const,
  promotions: () => ["admin", "catalog", "promotions"] as const,
  coupons: () => ["admin", "catalog", "coupons"] as const,
  banners: () => ["admin", "catalog", "banners"] as const,
  page: (slug: string) => ["admin", "catalog", "page", slug] as const,
  faq: () => ["admin", "catalog", "faq"] as const,
  reviews: (q: Query) => ["admin", "catalog", "reviews", q] as const,
  delivery: () => ["admin", "catalog", "delivery"] as const,
  apiDocs: () => ["admin", "catalog", "api-docs"] as const,
};

/** Storefront data that admin edits change: mark it stale so the shop shows the edit on its next view. */
function storefrontChanged(qc: QueryClient) {
  void qc.invalidateQueries({ predicate: (q) => q.queryKey[0] !== "admin", refetchType: "none" });
}

/** Admin screens always edit the English source text; translations are separate fields. */
const EN = { headers: { "Accept-Language": "en" } };

// ---------------------------------------------------------------- products
export interface ProductsPage {
  items: AdminProductRow[];
  meta: PageMeta & { filtered?: number; all?: number };
}

export function useAdminProducts(query: Query) {
  return useQuery({
    queryKey: adminCatalogKeys.products(query),
    queryFn: () => apiPage<AdminProductRow>("admin.products.list", { query, ...EN }) as Promise<ProductsPage>,
    placeholderData: keepPreviousData,
  });
}

/** Every product id (for the CSV preview's "new / update" column). Walks the paged list. */
export function useAllProductIds() {
  return useQuery({
    queryKey: ["admin", "catalog", "products", "all-ids"],
    queryFn: async () => {
      const ids: string[] = [];
      for (let page = 1; page < 50; page++) {
        const res = await apiPage<AdminProductRow>("admin.products.list", { query: { page, pageSize: 100 }, ...EN });
        ids.push(...res.items.map((p) => p.id));
        if (page * res.meta.pageSize >= res.meta.total || !res.items.length) break;
      }
      return ids;
    },
  });
}

/** One product with everything the editor needs (GET /admin/products?ids=<slug>&detail=true). */
export function useAdminProduct(id: string | undefined) {
  return useQuery({
    queryKey: adminCatalogKeys.product(id ?? "new"),
    enabled: !!id && id !== "new",
    queryFn: async () => {
      const page = await apiPage<AdminProduct>("admin.products.list", { query: { ids: id!, detail: true }, ...EN });
      const p = page.items.find((x) => x.id === id);
      if (!p) throw Object.assign(new Error("Product not found"), { status: 404 });
      return p;
    },
  });
}

export function useSaveProduct() {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent: true },
    mutationFn: ({ id, input }: { id: string; input: ProductInput }) => api<AdminProduct>("admin.products.save", { params: { id }, body: input }),
    onSuccess: (p) => {
      qc.setQueryData(adminCatalogKeys.product(p.id), p);
      void qc.invalidateQueries({ queryKey: ["admin", "catalog", "products"] });
      void qc.invalidateQueries({ queryKey: ["admin", "catalog", "inventory"] });
      storefrontChanged(qc);
    },
  });
}

export function useDeleteProduct() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>("admin.products.delete", { params: { id } }),
    onSuccess: (_d, id) => {
      qc.removeQueries({ queryKey: adminCatalogKeys.product(id) });
      void qc.invalidateQueries({ queryKey: ["admin", "catalog", "products"] });
      storefrontChanged(qc);
    },
  });
}

export function useBulkProducts() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (b: BulkAction) => api<BulkResult>("admin.products.bulk", { body: b }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.all });
      storefrontChanged(qc);
    },
  });
}

export function useImportProducts() {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent: true },
    mutationFn: (b: ImportRequest) => api<ImportResult>("admin.products.bulkImport", { body: b }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.all });
      storefrontChanged(qc);
    },
  });
}

/** POST /admin/media (multipart). Returns the stored image URL. */
export function useUploadMedia() {
  return useMutation({
    mutationFn: ({ file, purpose }: { file: Blob; purpose: "product" | "banner" | "cut" }) => {
      const form = new FormData();
      form.append("file", file, file instanceof File ? file.name : "image.jpg");
      form.append("for", purpose);
      return api<MediaUpload>("admin.media.upload", { body: form });
    },
  });
}

// ---------------------------------------------------------------- categories & option library
/** Categories in English with product counts per subcategory (the public list; there is no admin list endpoint). */
export function useAdminCategories() {
  return useQuery({ queryKey: adminCatalogKeys.categories(), queryFn: () => api<Category[]>("catalog.categories", EN) });
}

function useCategoryMutation<V, R>(fn: (v: V) => Promise<R>, silent = false) {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent },
    mutationFn: fn,
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.categories() });
      storefrontChanged(qc);
    },
  });
}

export const useSaveCategory = () =>
  useCategoryMutation(({ id, input }: { id: string; input: CategoryInput }) => api<Category>("admin.categories.save", { params: { id }, body: input }), true);
export const useDeleteCategory = () => useCategoryMutation((id: string) => api<void>("admin.categories.delete", { params: { id } }));
export const useAddSubcategory = () =>
  useCategoryMutation(({ categoryId, label }: { categoryId: string; label: string }) => api<{ id: string; label: string }>("admin.subcategories.save", { params: { id: categoryId }, body: { label } }), true);
export const useDeleteSubcategory = () =>
  useCategoryMutation(({ categoryId, subId }: { categoryId: string; subId: string }) => api<void>("admin.subcategories.delete", { params: { id: categoryId, subId } }));

export type LibraryChoice = OptionChoice & { usage?: number };
export type LibraryGroup = Omit<OptionGroup, "choices"> & { usage?: number; choices: LibraryChoice[] };

export function useOptionLibrary() {
  return useQuery({ queryKey: adminCatalogKeys.options(), queryFn: () => api<LibraryGroup[]>("admin.options.get", EN) });
}

export function useSaveOptionLibrary() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (groups: OptionGroup[]) => api<LibraryGroup[]>("admin.options.save", { body: { groups } }),
    onSuccess: (data) => {
      qc.setQueryData(adminCatalogKeys.options(), data);
      storefrontChanged(qc);
    },
  });
}

// ---------------------------------------------------------------- inventory
export function useInventory(query: Query) {
  return useQuery({
    queryKey: adminCatalogKeys.inventory(query),
    queryFn: async () => {
      const page = await apiPage<InventoryRow>("admin.inventory.list", { query });
      return { items: page.items, meta: page.meta as InventoryMeta };
    },
    placeholderData: keepPreviousData,
  });
}

export function useUpdateStock() {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent: true },
    mutationFn: ({ productId, update }: { productId: string; update: InventoryUpdate }) =>
      api<InventoryUpdateResult>("admin.inventory.update", { params: { productId }, body: update }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ["admin", "catalog", "inventory"] });
      void qc.invalidateQueries({ queryKey: ["admin", "catalog", "products"] });
      storefrontChanged(qc);
    },
  });
}

// ---------------------------------------------------------------- promotions & coupons
export function usePromotions() {
  return useQuery({ queryKey: adminCatalogKeys.promotions(), queryFn: () => api<PromotionAdmin[]>("admin.promotions.list") });
}

export function useSavePromotion() {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent: true },
    mutationFn: ({ id, input }: { id: string; input: PromotionInput }) => api<PromotionAdmin>("admin.promotions.save", { params: { id }, body: input }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.promotions() });
      storefrontChanged(qc);
    },
  });
}

export function useDeletePromotion() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>("admin.promotions.delete", { params: { id } }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.promotions() });
      storefrontChanged(qc);
    },
  });
}

export function useCoupons() {
  return useQuery({ queryKey: adminCatalogKeys.coupons(), queryFn: () => api<CouponAdmin[]>("admin.coupons.list") });
}

export function useSaveCoupon() {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent: true },
    mutationFn: ({ code, input }: { code: string; input: CouponInput }) => api<CouponAdmin>("admin.coupons.save", { params: { code }, body: input }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.coupons() });
      storefrontChanged(qc);
    },
  });
}

export function useDeleteCoupon() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (code: string) => api<void>("admin.coupons.delete", { params: { code } }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.coupons() });
      storefrontChanged(qc);
    },
  });
}

// ---------------------------------------------------------------- banners
export function useAdminBanners() {
  return useQuery({ queryKey: adminCatalogKeys.banners(), queryFn: () => api<Banner[]>("admin.banners.list") });
}

export function useSaveBanner() {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent: true },
    mutationFn: ({ id, input }: { id: string; input: BannerInput }) => api<Banner>("admin.banners.save", { params: { id }, body: input }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.banners() });
      storefrontChanged(qc);
    },
  });
}

/** Quick on/off from the list (optimistic). */
export function useToggleBanner() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (b: Banner) => {
      const { id, sort: _sort, ...input } = b;
      void _sort;
      return api<Banner>("admin.banners.save", { params: { id }, body: { ...input, active: !b.active } });
    },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.banners() });
      storefrontChanged(qc);
    },
  });
}

export function useDeleteBanner() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api<void>("admin.banners.delete", { params: { id } }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.banners() });
      storefrontChanged(qc);
    },
  });
}

/** Saves a new slide order. Optimistic: the list moves at once and rolls back if the save fails. */
export function useReorderBanners() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (order: string[]) => api<{ order: string[] }>("admin.banners.reorder", { body: { order } }),
    onMutate: async (order) => {
      await qc.cancelQueries({ queryKey: adminCatalogKeys.banners() });
      const prev = qc.getQueryData<Banner[]>(adminCatalogKeys.banners());
      if (prev) qc.setQueryData(adminCatalogKeys.banners(), order.map((id, i) => ({ ...prev.find((b) => b.id === id)!, sort: i + 1 })).filter((b) => b.id));
      return { prev };
    },
    onError: (_e, _v, ctx) => {
      if (ctx?.prev) qc.setQueryData(adminCatalogKeys.banners(), ctx.prev);
    },
    onSettled: () => {
      void qc.invalidateQueries({ queryKey: adminCatalogKeys.banners() });
      storefrontChanged(qc);
    },
  });
}

// ---------------------------------------------------------------- pages & FAQ
/** A CMS page with all languages and earlier versions (GET /pages/:slug?all=1 as staff). */
export function useContentPage(slug: string) {
  return useQuery({ queryKey: adminCatalogKeys.page(slug), queryFn: () => api<ContentPage>("content.page", { params: { slug }, query: { all: 1 }, ...EN }) });
}

export function useSavePage() {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent: true },
    mutationFn: ({ slug, page }: { slug: string; page: Pick<ContentPage, "title" | "body" | "i18n"> }) =>
      api<ContentPage>("admin.content.save", { params: { slug }, body: page }),
    onSuccess: (page, { slug }) => {
      qc.setQueryData(adminCatalogKeys.page(slug), page);
      storefrontChanged(qc);
    },
  });
}

export function useFaq() {
  return useQuery({ queryKey: adminCatalogKeys.faq(), queryFn: () => api<FaqItem[]>("content.faq", { query: { all: 1 }, ...EN }) });
}

export function useSaveFaq() {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent: true },
    mutationFn: (items: FaqItem[]) => api<{ count: number; updatedAt: string; items?: FaqItem[] }>("admin.faq.save", { body: { items } }),
    onSuccess: (res, items) => {
      qc.setQueryData(adminCatalogKeys.faq(), res.items ?? items);
      storefrontChanged(qc);
    },
  });
}

// ---------------------------------------------------------------- reviews
export function useAdminReviews(query: Query) {
  return useQuery({
    queryKey: adminCatalogKeys.reviews(query),
    queryFn: async () => {
      const page = await apiPage<AdminReview>("admin.reviews.list", { query });
      return { items: page.items, meta: page.meta as ReviewsMeta };
    },
    placeholderData: keepPreviousData,
  });
}

function useReviewMutation<V>(fn: (v: V) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ["admin", "catalog", "reviews"] });
      storefrontChanged(qc);
    },
  });
}

export const useSetReviewStatus = () =>
  useReviewMutation(({ id, status }: { id: string; status: "published" | "hidden" }) => api<AdminReview>("admin.reviews.update", { params: { id }, body: { status } }));
export const useReplyReview = () => useReviewMutation(({ id, text }: { id: string; text: string }) => api<AdminReview>("admin.reviews.reply", { params: { id }, body: { text } }));
export const useDeleteReview = () => useReviewMutation((id: string) => api<void>("admin.reviews.delete", { params: { id } }));
export const useDeleteReviewComment = () =>
  useReviewMutation(({ id, commentId }: { id: string; commentId: string }) => api<void>("admin.reviews.deleteComment", { params: { id, commentId } }));

// ---------------------------------------------------------------- delivery
export function useDeliverySettings() {
  return useQuery({ queryKey: adminCatalogKeys.delivery(), queryFn: () => api<DeliverySettings>("admin.delivery.get") });
}

export function useSaveDeliverySettings() {
  const qc = useQueryClient();
  return useMutation({
    meta: { silent: true },
    mutationFn: (s: DeliverySettings) => api<DeliverySettings>("admin.delivery.save", { body: s }),
    onSuccess: (data) => {
      qc.setQueryData(adminCatalogKeys.delivery(), data);
      storefrontChanged(qc);
    },
  });
}

// ---------------------------------------------------------------- API settings
export interface EndpointSpec {
  auth?: "public" | "shopper" | "customer" | "admin";
  req?: { params?: Record<string, unknown>; query?: Record<string, unknown>; body?: Record<string, unknown> };
  res?: unknown;
  meta?: unknown;
  status?: number;
  errors?: [number, string, string][];
}
export interface ApiDocs {
  descriptions: Record<string, string>;
  specs: Record<string, EndpointSpec>;
  errorShape: unknown;
}

/** Endpoint descriptions and request / response examples (prototype api.js + api-spec.js), loaded on demand. */
export function useApiDocs() {
  return useQuery({
    queryKey: adminCatalogKeys.apiDocs(),
    staleTime: Infinity,
    queryFn: async (): Promise<ApiDocs> => {
      const [endpoints, spec] = await Promise.all([import("@/mocks/seed/endpoints.json"), import("@/mocks/seed/api-spec.json")]);
      const list = endpoints.default as Record<string, { description?: string }>;
      const s = spec.default as unknown as { endpoints: Record<string, EndpointSpec>; errorShape: unknown };
      return { descriptions: Object.fromEntries(Object.entries(list).map(([k, v]) => [k, v.description ?? ""])), specs: s.endpoints, errorShape: s.errorShape };
    },
  });
}