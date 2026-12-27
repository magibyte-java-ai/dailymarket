import { useEffect, useRef } from "react";
import type { InfiniteData } from "@tanstack/react-query";
import type { Paged } from "@/api/client";
import type { ProductSummary } from "@/api/types";
import { useI18n } from "@/i18n";
import { GRID, ProductCard, ProductCardSkeleton } from "./ProductCard";

interface FeedQuery {
  data?: InfiniteData<Paged<ProductSummary>, unknown>;
  hasNextPage: boolean;
  isFetchingNextPage: boolean;
  fetchNextPage: () => unknown;
}

/**
 * Product grid with infinite scroll (prototype catalog.js "feed"): the next page loads when the footer comes
 * within ~600 px of the viewport, with a "Load more" button as a fallback.
 */
export function ProductFeed({ query }: { query: FeedQuery }) {
  const { t } = useI18n();
  const footer = useRef<HTMLDivElement>(null);
  const items = query.data?.pages.flatMap((p) => p.items) ?? [];
  const total = query.data?.pages[0]?.meta.total ?? items.length;
  const pageSize = query.data?.pages[0]?.meta.pageSize ?? 10;
  const { hasNextPage, isFetchingNextPage, fetchNextPage } = query;

  useEffect(() => {
    const el = footer.current;
    if (!el || !hasNextPage || typeof IntersectionObserver === "undefined") return;
    const io = new IntersectionObserver((entries) => {
      if (entries.some((e) => e.isIntersecting) && !isFetchingNextPage) void fetchNextPage();
    }, { rootMargin: "0px 0px 600px 0px" });
    io.observe(el);
    return () => io.disconnect();
  }, [hasNextPage, isFetchingNextPage, fetchNextPage]);

  return (
    <>
      <div className={GRID}>
        {items.map((p) => (
          <ProductCard key={p.id} product={p} />
        ))}
        {isFetchingNextPage && Array.from({ length: Math.min(5, total - items.length) }, (_, i) => <ProductCardSkeleton key={`s${i}`} />)}
      </div>
      <div ref={footer}>
        <p className="sr-only" aria-live="polite">{t("Showing {n} of {total} items", { n: items.length, total })}</p>
        {hasNextPage ? (
          <div className="flex flex-col items-center gap-2 py-6 text-xs text-stone-500">
            <span>{t("Showing {n} of {total} items", { n: items.length, total })}</span>
            <button type="button" className="btn btn-outline" disabled={isFetchingNextPage} onClick={() => void fetchNextPage()}>
              {t("Load more")}
            </button>
          </div>
        ) : (
          total > pageSize && <p className="py-6 text-center text-xs text-stone-500">{t("You've seen all {total} items", { total })}</p>
        )}
      </div>
    </>
  );
}
