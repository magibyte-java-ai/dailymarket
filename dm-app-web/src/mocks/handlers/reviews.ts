/* Mock handlers: Product reviews: catalog.reviews, reviews.*. */
import { HttpResponse, type RequestHandler } from "msw";
import type { Review, ReviewComment } from "@/api/types";
import { filterAndSortReviews, isReviewSort, MAX_REVIEW_PHOTOS, MIN_REVIEW_TEXT, reviewerName, summarizeReviews } from "@/features/reviews/lib";
import type { ReviewsPayload } from "@/features/reviews/types";
import { nowIso, persist } from "../db";
import { body, conflict, created, currentUser, invalid, notFound, ok, problem, query, requireCustomer, route, rule } from "../http";
import { findProduct, orders, reviews, type ReviewRecord } from "../shared";

const isPublished = (r: ReviewRecord) => (r.status ?? "published") === "published";

/** Published reviews of a product → summary (always computed from the reviews slice). */
export const reviewSummaryFor = (productId: string) => summarizeReviews(reviews().filter((r) => r.productId === productId && isPublished(r)));

/** Did this customer receive the product in a delivered order? (→ "Verified purchase") */
export const hasReceived = (customerId: string, productId: string) =>
  orders().some((o) => o.customerId === customerId && o.status === "delivered" && o.items.some((i) => i.productId === productId));

/**
 * Who is voting: the customer, else the guest's device id (X-Device-Id) or cart id.
 * Guests may vote "helpful" (auth level "shopper").
 */
function voterId(request: Request): string | null {
  const u = currentUser(request);
  if (u) return u.id;
  const device = request.headers.get("X-Device-Id") ?? request.headers.get("X-Cart-Id");
  return device ? `guest:${device}` : null;
}

/** API view of a stored review for this viewer: no owner id or voter list, plus mine / votedHelpful. */
export function reviewView(r: ReviewRecord, viewer: string | null): Review {
  const { customerId, votes, ...rest } = r;
  return { ...rest, photos: rest.photos ?? [], comments: rest.comments ?? [], mine: !!viewer && customerId === viewer, votedHelpful: !!viewer && (votes ?? []).includes(viewer) };
}

function validate(b: { rating?: unknown; text?: unknown; photos?: unknown }) {
  const fields: Record<string, string> = {};
  const rating = Number(b.rating);
  if (!Number.isInteger(rating) || rating < 1 || rating > 5) fields.rating = "Choose a star rating.";
  if (String(b.text ?? "").trim().length < MIN_REVIEW_TEXT) fields.text = "Write at least 10 characters.";
  if (Array.isArray(b.photos) && b.photos.length > MAX_REVIEW_PHOTOS) fields.photos = `Add up to ${MAX_REVIEW_PHOTOS} photos.`;
  return fields;
}

async function toDataUrl(file: File): Promise<string> {
  const bytes = new Uint8Array(await file.arrayBuffer());
  let bin = "";
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return `data:${file.type || "image/jpeg"};base64,${btoa(bin)}`;
}

type ReviewBody = { rating?: number; title?: string; text?: string; photos?: string[] };

export const handlers: RequestHandler[] = [
  route("catalog.reviews", ({ request, params }) => {
    const productId = String(params.id);
    if (!findProduct(productId)) return notFound("Product", productId);
    const q = query(request);
    const user = currentUser(request);
    const viewer = voterId(request);
    const published = reviews().filter((r) => r.productId === productId && isPublished(r));
    const sort = q.get("sort");
    const list = filterAndSortReviews(published, {
      sort: isReviewSort(sort) ? sort : "recent",
      stars: Number(q.get("stars")) || null,
      photos: q.get("photos") === "true" || q.get("photos") === "1",
    });
    const page = Math.max(1, Number(q.get("page")) || 1);
    const pageSize = Math.min(50, Math.max(1, Number(q.get("pageSize")) || 5));
    const mine = user?.kind === "customer" ? reviews().find((r) => r.productId === productId && r.customerId === user.id) ?? null : null;
    const data: ReviewsPayload = {
      summary: summarizeReviews(published),
      reviews: list.slice((page - 1) * pageSize, page * pageSize).map((r) => reviewView(r, viewer)),
      myReview: mine ? reviewView(mine, viewer) : null,
      canReview: user?.kind === "customer" && !mine,
      verifiedBuyer: user?.kind === "customer" ? hasReceived(user.id, productId) : false,
    };
    return HttpResponse.json({ data, meta: { page, pageSize, total: list.length } } as never);
  }),

  route("reviews.create", async ({ request, params }) => {
    const user = requireCustomer(request);
    const productId = String(params.id);
    if (!findProduct(productId)) return notFound("Product", productId);
    const b = await body<ReviewBody>(request);
    const fields = validate(b);
    if (Object.keys(fields).length) return invalid(fields);
    if (reviews().some((r) => r.productId === productId && r.customerId === user.id)) {
      return conflict("ALREADY_REVIEWED", "You already reviewed this product. Edit your review instead.");
    }
    const r: ReviewRecord = {
      id: `rev_${Date.now().toString(36)}`, productId, customerId: user.id, votes: [],
      author: reviewerName(user.name), rating: Number(b.rating), title: String(b.title ?? "").trim().slice(0, 80), text: String(b.text).trim().slice(0, 1000),
      photos: (b.photos ?? []).slice(0, MAX_REVIEW_PHOTOS), date: nowIso(), verified: hasReceived(user.id, productId),
      helpful: 0, status: "published", reply: null, comments: [],
    };
    reviews().unshift(r);
    persist();
    return created({ review: reviewView(r, user.id), summary: reviewSummaryFor(productId) });
  }),

  route("reviews.update", async ({ request, params }) => {
    const user = requireCustomer(request);
    const r = reviews().find((x) => x.id === String(params.reviewId));
    if (!r) return notFound("Review", params.reviewId);
    if (r.customerId !== user.id) return problem(403, "FORBIDDEN", "FORBIDDEN", "You can only edit your own review.");
    const b = await body<ReviewBody>(request);
    const fields = validate({ rating: b.rating ?? r.rating, text: b.text ?? r.text, photos: b.photos });
    if (Object.keys(fields).length) return invalid(fields);
    if (b.rating != null) r.rating = Number(b.rating);
    if (b.title != null) r.title = String(b.title).trim().slice(0, 80);
    if (b.text != null) r.text = String(b.text).trim().slice(0, 1000);
    if (b.photos) r.photos = b.photos.slice(0, MAX_REVIEW_PHOTOS);
    r.date = nowIso();
    r.verified = hasReceived(user.id, r.productId);
    persist();
    return ok({ review: reviewView(r, user.id), summary: reviewSummaryFor(r.productId) });
  }),

  route("reviews.uploadPhoto", async ({ request }) => {
    requireCustomer(request);
    let file: File | null = null;
    try {
      const form = await request.formData();
      const f = form.get("file");
      file = f instanceof File ? f : null;
    } catch {
      file = null;
    }
    if (!file) return invalid({ file: "Choose a photo to upload." });
    if (!/^image\/(jpeg|png|webp)$/.test(file.type)) return invalid({ file: "Use a JPG, PNG or WebP photo." });
    if (file.size > 5 * 1024 * 1024) return invalid({ file: "Photos can be up to 5 MB." });
    return created({ url: await toDataUrl(file) });
  }),

  route("reviews.helpful", ({ request, params }) => {
    const r = reviews().find((x) => x.id === String(params.id));
    if (!r) return notFound("Review", params.id);
    const voter = voterId(request);
    if (!voter) return invalid({ device: "Missing X-Device-Id header" });
    if (r.customerId && r.customerId === voter) return rule("OWN_REVIEW", "You can't vote on your own review.");
    r.votes = r.votes ?? [];
    if (r.votes.includes(voter)) return conflict("ALREADY_VOTED", "You already found this helpful.");
    r.votes.push(voter);
    r.helpful = (r.helpful ?? 0) + 1;
    persist();
    return ok({ id: r.id, helpful: r.helpful, votedHelpful: true });
  }),

  route("reviews.comment", async ({ request, params }) => {
    const user = requireCustomer(request);
    const r = reviews().find((x) => x.id === String(params.id));
    if (!r) return notFound("Review", params.id);
    const { text } = await body<{ text?: string }>(request);
    const t = String(text ?? "").trim();
    if (t.length < 2) return invalid({ text: "Write a comment first." });
    const c: ReviewComment = { id: `cmt_${Date.now().toString(36)}`, author: reviewerName(user.name), text: t.slice(0, 500), at: nowIso(), staff: false };
    r.comments = [...(r.comments ?? []), c];
    persist();
    return created(c);
  }),
];
