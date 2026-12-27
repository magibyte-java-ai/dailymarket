/* Pure review logic shared by the reviews UI and the mock API (prototype store.getReviews / getReviewSummary). */
import type { Review, ReviewSummary } from "@/api/types";

export type ReviewSort = "recent" | "helpful" | "high" | "low";

export const REVIEW_SORTS: { id: ReviewSort; label: string }[] = [
  { id: "recent", label: "Most recent" },
  { id: "helpful", label: "Most helpful" },
  { id: "high", label: "Highest rating" },
  { id: "low", label: "Lowest rating" },
];

export const isReviewSort = (s: string | null | undefined): s is ReviewSort => REVIEW_SORTS.some((x) => x.id === s);

type Rated = Pick<Review, "rating" | "photos">;

/** Average (1 decimal), count, 5→1 distribution and how many have photos. */
export function summarizeReviews(list: Rated[]): ReviewSummary {
  const distribution: ReviewSummary["distribution"] = { "1": 0, "2": 0, "3": 0, "4": 0, "5": 0 };
  let sum = 0;
  for (const r of list) {
    const n = Math.min(5, Math.max(1, Math.round(r.rating))) as 1 | 2 | 3 | 4 | 5;
    distribution[String(n) as keyof typeof distribution]++;
    sum += n;
  }
  const count = list.length;
  return {
    average: count ? Math.round((sum / count) * 10) / 10 : 0,
    count,
    distribution,
    withPhotos: list.filter((r) => r.photos && r.photos.length > 0).length,
  };
}

/** Share of reviews with `stars` stars, as a whole percentage (for the bars). */
export const starShare = (s: ReviewSummary, stars: 1 | 2 | 3 | 4 | 5) => (s.count ? Math.round((s.distribution[String(stars) as "1"] / s.count) * 100) : 0);

export interface ReviewFilter {
  stars?: number | null;
  photos?: boolean;
  sort?: ReviewSort;
}

type Listable = Pick<Review, "rating" | "photos" | "helpful" | "date">;

/** Filter by stars / photos and sort; ties go to the newest. */
export function filterAndSortReviews<T extends Listable>(list: T[], f: ReviewFilter = {}): T[] {
  let out = list;
  if (f.stars) out = out.filter((r) => r.rating === Number(f.stars));
  if (f.photos) out = out.filter((r) => r.photos && r.photos.length > 0);
  const newest = (a: T, b: T) => new Date(b.date).getTime() - new Date(a.date).getTime();
  const by: Record<ReviewSort, (a: T, b: T) => number> = {
    recent: newest,
    helpful: (a, b) => b.helpful - a.helpful,
    high: (a, b) => b.rating - a.rating,
    low: (a, b) => a.rating - b.rating,
  };
  const cmp = by[f.sort ?? "recent"] ?? newest;
  return [...out].sort((a, b) => cmp(a, b) || newest(a, b));
}

/** "John Daily" → "John D." (how reviewers are shown). */
export function reviewerName(fullName: string): string {
  const [first = "", second = ""] = fullName.trim().split(/\s+/);
  return second ? `${first} ${second[0]}.` : first;
}

/** Labels under the star picker, index = rating. */
export const RATING_WORDS = ["Tap a star", "Poor", "Fair", "Good", "Very good", "Excellent"];

export const MAX_REVIEW_PHOTOS = 3;
export const MIN_REVIEW_TEXT = 10;
