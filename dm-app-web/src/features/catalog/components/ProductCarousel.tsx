import { useId, useRef } from "react";
import { Link } from "react-router";
import { ChevronRight } from "lucide-react";
import type { ProductSummary } from "@/api/types";
import { useI18n } from "@/i18n";
import { ProductCard, ProductCardSkeleton } from "./ProductCard";

/** Horizontal product row with "See all" and arrow buttons (Weekly Deals, New Arrival, Often Bought With…). */
export function ProductCarousel({ title, products, seeAllHref, loading = false }: { title: string; products?: ProductSummary[]; seeAllHref?: string; loading?: boolean }) {
  const { t } = useI18n();
  const id = useId();
  const row = useRef<HTMLDivElement>(null);
  if (!loading && !products?.length) return null;
  const scroll = (dir: number) => row.current?.scrollBy({ left: dir * row.current.clientWidth * 0.8, behavior: "smooth" });

  return (
    <section className="mt-8" aria-labelledby={id}>
      <div className="flex items-center justify-between">
        <h2 id={id} className="text-lg font-bold">{title}</h2>
        {seeAllHref && (
          <Link to={seeAllHref} className="text-sm font-semibold text-brand-700 hover:underline">
            {t("See all")}
          </Link>
        )}
      </div>
      <div className="relative mt-3">
        <div ref={row} className="no-scrollbar flex snap-x gap-3 overflow-x-auto scroll-smooth pb-1">
          {loading
            ? Array.from({ length: 6 }, (_, i) => <ProductCardSkeleton key={i} compact />)
            : products!.map((p) => (
                <div key={p.id} className="flex snap-start">
                  <ProductCard product={p} compact />
                </div>
              ))}
        </div>
        {!loading && (
          <button type="button" onClick={() => scroll(1)} aria-label={`Scroll ${title} right`} className="absolute top-1/3 -right-3 hidden size-8 items-center justify-center rounded-full border border-stone-200 bg-white shadow md:flex">
            <ChevronRight className="size-4" />
          </button>
        )}
      </div>
    </section>
  );
}
