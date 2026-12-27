import { useState } from "react";
import { Link, useNavigate } from "react-router";
import { toast } from "sonner";
import type { ProductSummary } from "@/api/types";
import { ProductImage } from "@/components/common/states";
import { useAddToCart } from "@/features/cart/api";
import { WishlistButton } from "@/features/wishlist/components/WishlistButton";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useAutoPromotions, useFetchProduct, usePrefetchProduct } from "../api";
import { discountPct, firstInStock, promoBadgeText, promotionFor } from "../lib";

/**
 * Product tile: photo with deal / NEW / promotion / out-of-stock badges, wishlist heart, name, size, price and
 * Add to cart. Like the prototype, products that need a choice (options, or more than 3 sizes) open the product
 * page; simple products are added straight away with their first size in stock.
 */
export function ProductCard({ product: p, compact = false }: { product: ProductSummary; compact?: boolean }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const prefetch = usePrefetchProduct();
  const fetchProduct = useFetchProduct();
  const addToCart = useAddToCart();
  const { data: promos } = useAutoPromotions();
  const [busy, setBusy] = useState(false);

  const pct = discountPct(p.price, p.compareAt);
  const promo = promotionFor(promos, p);
  const badge = promo ? promoBadgeText(promo) : "";
  const href = `/product/${encodeURIComponent(p.id)}`;
  const warm = () => prefetch(p.id);

  const quickAdd = async () => {
    setBusy(true);
    try {
      const full = await fetchProduct(p.id);
      const v = firstInStock(full);
      if (full.optionGroups.length || full.variants.length > 3 || !v) {
        navigate(href);
        return;
      }
      await addToCart.mutateAsync({ productId: p.id, variantId: v.id, qty: 1, cut: null, addons: [] });
      toast.success(t("Item added to cart!"));
    } catch {
      /* the mutation cache shows the error toast */
    } finally {
      setBusy(false);
    }
  };

  return (
    <article
      className={cn("group relative flex flex-col overflow-hidden rounded-xl border border-stone-200 bg-white transition hover:shadow-md", compact && "w-40 shrink-0 sm:w-44")}
      onMouseEnter={warm}
      onFocus={warm}
    >
      <Link to={href} className="relative block aspect-[4/3] overflow-hidden bg-white" aria-label={`${t("View")} ${p.name}`}>
        <span className="flex h-full items-center justify-center p-2 transition group-hover:scale-105">
          <ProductImage src={p.image} emoji={p.emoji} alt="" className="h-full w-full" />
        </span>
        {pct > 0 && <span className="absolute top-2 left-2 rounded-full bg-deal px-2 py-0.5 text-[11px] font-bold text-white">-{pct}%</span>}
        {p.isNew && !pct && <span className="absolute top-2 left-2 rounded-full bg-brand-600 px-2 py-0.5 text-[11px] font-bold text-white">{t("NEW")}</span>}
        {badge && <span className="absolute bottom-2 left-2 rounded-full bg-deal px-2 py-0.5 text-[10px] font-bold text-white">🔥 {badge}</span>}
        {!p.inStock && <span className="absolute inset-x-0 bottom-0 bg-stone-900/70 py-1 text-center text-xs font-semibold text-white">{t("Out of stock")}</span>}
      </Link>
      <WishlistButton product={p} className="absolute top-2 right-2" />
      <div className="flex flex-1 flex-col p-3">
        <Link to={href} className="line-clamp-2 text-sm leading-snug font-semibold hover:text-brand-700">
          {p.name}
        </Link>
        {p.unitLabel && <p className="mt-0.5 text-xs text-stone-500">{p.unitLabel}</p>}
        <div className="mt-auto pt-3">
          <p className="text-sm font-bold">
            {formatRM(p.price)}
            {p.compareAt && p.compareAt > p.price ? <span className="ml-1.5 text-xs font-normal text-stone-400 line-through">{formatRM(p.compareAt)}</span> : null}
          </p>
          {p.inStock && p.hasOptions ? (
            <Link to={href} className="btn btn-primary btn-block mt-2">
              {t("Add to cart")}
            </Link>
          ) : (
            <button type="button" className="btn btn-primary btn-block mt-2" disabled={!p.inStock || busy} onClick={quickAdd}>
              {busy ? t("Adding…") : t("Add to cart")}
            </button>
          )}
        </div>
      </div>
    </article>
  );
}

export function ProductCardSkeleton({ compact = false }: { compact?: boolean }) {
  return (
    <div className={cn("rounded-xl border border-stone-200 bg-white p-3", compact && "w-40 shrink-0 sm:w-44")} aria-hidden="true">
      <div className="skeleton aspect-[4/3] rounded-lg" />
      <div className="skeleton mt-3 h-4 w-3/4 rounded" />
      <div className="skeleton mt-2 h-4 w-1/2 rounded" />
      <div className="skeleton mt-4 h-8 rounded-lg" />
    </div>
  );
}

export const GRID = "grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-5";

export function ProductGrid({ products }: { products: ProductSummary[] }) {
  return (
    <div className={GRID}>
      {products.map((p) => (
        <ProductCard key={p.id} product={p} />
      ))}
    </div>
  );
}

export function ProductGridSkeleton({ count = 10 }: { count?: number }) {
  const { t } = useI18n();
  return (
    <div className={GRID} aria-busy="true" aria-label={t("Loading")}>
      {Array.from({ length: count }, (_, i) => (
        <ProductCardSkeleton key={i} />
      ))}
    </div>
  );
}
