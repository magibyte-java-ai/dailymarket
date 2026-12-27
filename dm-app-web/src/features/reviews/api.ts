/* Product reviews: list + summary, write / edit, photo upload, helpful votes and comments. */
import { useInfiniteQuery, useMutation, useQueryClient, type InfiniteData } from "@tanstack/react-query";
import { api, apiPage } from "@/api/client";
import type { PageMeta, Review, ReviewComment } from "@/api/types";
import { catalogKeys } from "@/features/catalog/api";
import { KEYS, storage } from "@/lib/storage";
import type { HelpfulResult, ReviewInput, ReviewSaved, ReviewsPayload, ReviewsQuery, UploadedPhoto } from "./types";

export const reviewKeys = {
  all: ["reviews"] as const,
  product: (productId: string) => [...reviewKeys.all, productId] as const,
  list: (productId: string, q: ReviewsQuery) => [...reviewKeys.product(productId), q] as const,
};

/** Guests may vote "helpful": the server tells voters apart by this device id. */
export function deviceId(): string {
  let id = storage.get<string | null>(KEYS.deviceId, null);
  if (!id) {
    id = crypto.randomUUID();
    storage.set(KEYS.deviceId, id);
  }
  return id;
}

export interface ReviewsPage {
  data: ReviewsPayload;
  meta: PageMeta;
}

/** Summary + reviews for a product, 5 at a time ("Show more reviews"). */
export function useProductReviews(productId: string, q: ReviewsQuery) {
  const pageSize = q.pageSize ?? 5;
  return useInfiniteQuery({
    queryKey: reviewKeys.list(productId, q),
    queryFn: async ({ pageParam, signal }): Promise<ReviewsPage> => {
      // the payload is an object (summary + reviews) with list meta, so read the raw envelope
      const res = await apiPage<unknown>("catalog.reviews", {
        params: { id: productId },
        query: { sort: q.sort, stars: q.stars ?? undefined, photos: q.photos ? true : undefined, page: pageParam, pageSize },
        headers: { "X-Device-Id": deviceId() },
        signal,
      });
      return { data: res.items as unknown as ReviewsPayload, meta: res.meta };
    },
    initialPageParam: 1,
    getNextPageParam: (last) => (last.meta.page * last.meta.pageSize < last.meta.total ? last.meta.page + 1 : undefined),
    enabled: !!productId,
  });
}

type ReviewsCache = InfiniteData<ReviewsPage, number>;

/** Applies `fn` to every cached copy of a review of this product (all filters / sorts). */
function patchReview(qc: ReturnType<typeof useQueryClient>, productId: string, id: string, fn: (r: Review) => Review) {
  qc.setQueriesData<ReviewsCache>({ queryKey: reviewKeys.product(productId) }, (cache) =>
    cache
      ? {
          ...cache,
          pages: cache.pages.map((p) => ({
            ...p,
            data: { ...p.data, reviews: p.data.reviews.map((r) => (r.id === id ? fn(r) : r)), myReview: p.data.myReview?.id === id ? fn(p.data.myReview) : p.data.myReview },
          })),
        }
      : cache,
  );
}

/** Post a new review, or update `reviewId`. Validation errors are shown by the form (silent). */
export function useSaveReview(productId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ reviewId, input }: { reviewId?: string; input: ReviewInput }) =>
      reviewId
        ? api<ReviewSaved>("reviews.update", { params: { reviewId }, body: input })
        : api<ReviewSaved>("reviews.create", { params: { id: productId }, body: input }),
    meta: { silent: true },
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: reviewKeys.product(productId) });
      void qc.invalidateQueries({ queryKey: catalogKeys.product(productId) });
    },
  });
}

/** Uploads one photo (multipart) and returns its URL. */
export function useUploadReviewPhoto() {
  return useMutation({
    mutationFn: (file: Blob) => {
      const form = new FormData();
      form.append("file", file, file instanceof File ? file.name : "photo.jpg");
      return api<UploadedPhoto>("reviews.uploadPhoto", { body: form });
    },
  });
}

export function useMarkHelpful(productId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (reviewId: string) => api<HelpfulResult>("reviews.helpful", { params: { id: reviewId }, headers: { "X-Device-Id": deviceId() } }),
    onSuccess: (res) => patchReview(qc, productId, res.id, (r) => ({ ...r, helpful: res.helpful, votedHelpful: true })),
  });
}

export function useAddReviewComment(productId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ reviewId, text }: { reviewId: string; text: string }) => api<ReviewComment>("reviews.comment", { params: { id: reviewId }, body: { text } }),
    onSuccess: (c, { reviewId }) => patchReview(qc, productId, reviewId, (r) => ({ ...r, comments: [...r.comments, c] })),
  });
}
