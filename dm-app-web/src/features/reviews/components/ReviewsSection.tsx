import { Link, useLocation, useSearchParams } from "react-router";
import { useAuth } from "@/auth/AuthProvider";
import { ErrorState, Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useProductReviews } from "../api";
import { isReviewSort, REVIEW_SORTS, starShare, type ReviewSort } from "../lib";
import { ReviewForm } from "./ReviewForm";
import { ReviewItem } from "./ReviewItem";
import { Stars } from "./Stars";

const STARS = [5, 4, 3, 2, 1] as const;

/**
 * Customer reviews on the product page (prototype reviews.js section): summary + 5→1 bars (click to filter),
 * star / photo filters, sort, reviews 5 at a time. ?review=1 opens the write / edit form inline (guests are asked
 * to log in). Filters live in the URL (?rstars=5&rsort=helpful&rphotos=1) so links and Back work.
 */
export function ReviewsSection({ productId }: { productId: string; productName?: string }) {
  const { t } = useI18n();
  const { isLoggedIn, isAdmin } = useAuth();
  const { pathname } = useLocation();
  const [params, setParams] = useSearchParams();
  const stars = Number(params.get("rstars")) || null;
  const photos = params.get("rphotos") === "1";
  const sortParam = params.get("rsort");
  const sort: ReviewSort = isReviewSort(sortParam) ? sortParam : "recent";
  const writing = params.get("review") === "1";

  const q = useProductReviews(productId, { sort, stars, photos });
  const first = q.data?.pages[0]?.data;
  const summary = first?.summary;
  const mine = first?.myReview ?? null;
  const reviews = q.data?.pages.flatMap((p) => p.data.reviews) ?? [];
  const total = q.data?.pages[0]?.meta.total ?? 0;
  const customer = isLoggedIn && !isAdmin;

  /** Filter links keep the other filters but close the form (prototype filterLink). */
  const setFilter = (patch: Record<string, string | null>) => {
    const next = new URLSearchParams(params);
    ["review", "edit", "from", "rmore"].forEach((k) => next.delete(k));
    for (const [k, v] of Object.entries(patch)) {
      if (v) next.set(k, v);
      else next.delete(k);
    }
    setParams(next, { replace: true, preventScrollReset: true });
  };
  const closeForm = () => {
    const next = new URLSearchParams(params);
    next.delete("review");
    setParams(next, { replace: true, preventScrollReset: true });
  };
  const withoutReview = (() => {
    const next = new URLSearchParams(params);
    next.delete("review");
    const s = next.toString();
    return `${pathname}${s ? `?${s}` : ""}`;
  })();

  const chip = (label: string, active: boolean, patch: Record<string, string | null>) => (
    <button
      key={label}
      type="button"
      aria-pressed={active}
      onClick={() => setFilter(patch)}
      className={cn("rounded-full border px-3 py-1 text-xs font-semibold", active ? "border-brand-600 bg-brand-50 text-brand-700" : "border-stone-300 text-stone-700 hover:border-brand-600")}
    >
      {label}
    </button>
  );

  return (
    <section id="reviews" className="mt-10 scroll-mt-24" aria-labelledby="reviews-title">
      <div className="flex flex-wrap items-end justify-between gap-2">
        <h2 id="reviews-title" className="text-lg font-bold">{t("Customer reviews")}</h2>
        {!writing && (
          <Link to={`${pathname}?review=1`} preventScrollReset className={cn("btn btn-sm", mine ? "btn-outline" : "btn-primary")}>
            {mine ? t("Edit your review") : t("Write a review")}
          </Link>
        )}
      </div>

      {q.isPending ? (
        <div className="flex justify-center py-10"><Spinner /></div>
      ) : q.isError ? (
        <ErrorState error={q.error} onRetry={() => q.refetch()} />
      ) : (
        <div className="mt-4 grid gap-6 md:grid-cols-[16rem_1fr]">
          <div className="card h-fit p-4">
            {summary && summary.count ? (
              <>
                <p className="text-4xl font-bold">
                  {summary.average.toFixed(1)}
                  <span className="text-base font-normal text-stone-500"> / 5</span>
                </p>
                <Stars value={summary.average} className="size-5" />
                <p className="mt-1 text-xs text-stone-500">{summary.count === 1 ? t("1 review") : t("{n} reviews", { n: summary.count })}</p>
              </>
            ) : (
              <>
                <p className="font-semibold">{t("No reviews yet")}</p>
                <p className="text-xs text-stone-500">{t("Be the first to share your thoughts.")}</p>
              </>
            )}
            {summary && (
              <ul className="mt-3 space-y-1">
                {STARS.map((n) => {
                  const c = summary.distribution[String(n) as "1"];
                  return (
                    <li key={n}>
                      <Link
                        to={`${pathname}?rstars=${n}`}
                        replace
                        preventScrollReset
                        aria-label={t("{n} stars: {c} reviews", { n, c })}
                        aria-current={stars === n ? "true" : undefined}
                        className={cn("flex w-full items-center gap-2 rounded px-1 text-xs hover:bg-stone-50", stars === n && "bg-brand-50")}
                      >
                        <span className="w-8 text-left text-stone-600">{n} ★</span>
                        <span className="h-2 flex-1 overflow-hidden rounded-full bg-stone-100">
                          <span className="block h-full rounded-full bg-amber-400" style={{ width: `${starShare(summary, n)}%` }} />
                        </span>
                        <span className="w-8 text-right text-stone-500">{c}</span>
                      </Link>
                    </li>
                  );
                })}
              </ul>
            )}
          </div>

          <div className="min-w-0">
            {writing &&
              (customer ? (
                <ReviewForm key={mine?.id ?? "new"} productId={productId} mine={mine} verifiedBuyer={!!first?.verifiedBuyer} cancelHref={withoutReview} onDone={closeForm} />
              ) : (
                <div className="rounded-xl bg-stone-50 p-4 text-sm">
                  <p className="font-semibold">{t("Share your thoughts")}</p>
                  <p className="text-stone-600">{t("Log in to rate and review this product.")}</p>
                  <Link to={`/login?next=${encodeURIComponent(`${pathname}?review=1`)}`} className="btn btn-primary btn-sm mt-3">{t("Log in to write a review")}</Link>
                </div>
              ))}
            {summary && summary.count > 0 ? (
              <>
                <div className="mt-1 flex flex-wrap items-center justify-between gap-2">
                  <div className="flex flex-wrap gap-2" role="group" aria-label={t("Filter reviews")}>
                    {chip(t("All"), !stars && !photos, { rstars: null, rphotos: null })}
                    {STARS.map((n) => chip(`${n} ★`, stars === n, { rstars: String(n) }))}
                    {!!summary.withPhotos && chip(`📷 ${t("With photos")}`, photos, { rphotos: photos ? null : "1" })}
                  </div>
                  <label className="flex items-center gap-2 text-xs">
                    <span className="text-stone-500">{t("Sort")}</span>
                    <select
                      className="input h-8 w-auto py-0 text-xs"
                      value={sort}
                      onChange={(e) => {
                        const next = new URLSearchParams(params);
                        next.set("rsort", e.target.value);
                        next.delete("rmore");
                        setParams(next, { replace: true, preventScrollReset: true });
                      }}
                    >
                      {REVIEW_SORTS.map((s) => (
                        <option key={s.id} value={s.id}>{t(s.label)}</option>
                      ))}
                    </select>
                  </label>
                </div>
                {reviews.length ? (
                  <ul className={cn("divide-y divide-stone-100", q.isFetching && !q.isFetchingNextPage && "opacity-60")}>
                    {reviews.map((r) => (
                      <ReviewItem key={r.id} review={r} productId={productId} />
                    ))}
                  </ul>
                ) : (
                  <p className="py-6 text-sm text-stone-500">{t("No reviews match this filter.")}</p>
                )}
                {q.hasNextPage && (
                  <button type="button" className="btn btn-outline btn-block mt-2" disabled={q.isFetchingNextPage} onClick={() => void q.fetchNextPage()}>
                    {q.isFetchingNextPage ? t("Loading…") : t("Show more reviews ({n})", { n: total - reviews.length })}
                  </button>
                )}
              </>
            ) : writing ? null : (
              <p className="text-sm text-stone-600">{t("No reviews yet for this product.")}</p>
            )}
          </div>
        </div>
      )}
    </section>
  );
}
