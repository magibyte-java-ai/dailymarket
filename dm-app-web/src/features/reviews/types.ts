/* Review request/response types not in api/types.ts. */
import type { Review, ReviewSummary } from "@/api/types";
import type { ReviewSort } from "./lib";

/** GET /products/:id/reviews `data` (meta carries page, pageSize, total of the filtered list). */
export interface ReviewsPayload {
  summary: ReviewSummary;
  reviews: Review[];
  myReview: Review | null;
  canReview: boolean;
  verifiedBuyer: boolean;
}

export interface ReviewsQuery {
  sort?: ReviewSort;
  stars?: number | null;
  photos?: boolean;
  pageSize?: number;
}

export interface ReviewInput {
  rating: number;
  title?: string;
  text: string;
  photos: string[];
}

/** POST/PATCH review response. */
export interface ReviewSaved {
  review: Review;
  summary: ReviewSummary;
}

export interface UploadedPhoto {
  url: string;
  width?: number;
  height?: number;
}

export interface HelpfulResult {
  id: string;
  helpful: number;
  votedHelpful: boolean;
}
