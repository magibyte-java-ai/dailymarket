import { useState, type ReactNode } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { ChevronDown, ChevronLeft } from "lucide-react";
import { isApiError } from "@/api/errors";
import type { ProductSummary } from "@/api/types";
import { EmptyState, ErrorState } from "@/components/common/states";
import { ReviewsSection } from "@/features/reviews/components/ReviewsSection";
import { useI18n } from "@/i18n";
import { useProduct, useProducts } from "../api";
import { BuyPanel } from "../components/BuyPanel";
import { ProductCarousel } from "../components/ProductCarousel";
import { ProductGallery } from "../components/ProductGallery";
import { galleryImages } from "../lib";
import type { ProductDetail } from "../types";
import { useTitle } from "../useTitle";

/** /product/:slug : gallery, buy box, product information, often bought with, reviews. */
export default function ProductPage() {
  const { slug = "" } = useParams();
  const { t } = useI18n();
  const navigate = useNavigate();
  const q = useProduct(slug);
  useTitle(q.data?.name ?? (q.isError ? t("Product not found") : null));

  if (q.isPending) return <ProductSkeleton />;
  if (q.isError) {
    if (isApiError(q.error) && q.error.status === 404) {
      return (
        <div className="mx-auto max-w-3xl px-4 py-8">
          <EmptyState title={t("Product not found")} text={t("This item may have been removed.")} action={<Link to="/shop" className="btn btn-primary">{t("Browse the market")}</Link>} />
        </div>
      );
    }
    return <ErrorState error={q.error} onRetry={() => q.refetch()} />;
  }

  const p = q.data;
  return (
    <div className="mx-auto max-w-6xl px-4 py-5">
      <button type="button" onClick={() => (window.history.length > 1 ? navigate(-1) : navigate("/shop"))} aria-label={t("Back")} className="mb-3 flex size-9 items-center justify-center rounded-full hover:bg-stone-100">
        <ChevronLeft className="size-5" />
      </button>
      {/* key: a new product starts with fresh picks and the first photo */}
      <ProductBody key={p.id} product={p} />
      <OftenBoughtWith product={p} />
      <ReviewsSection productId={p.id} productName={p.name} />
    </div>
  );
}

function ProductBody({ product: p }: { product: ProductDetail }) {
  const { t } = useI18n();
  const [img, setImg] = useState(0);
  const tiles = galleryImages(p);
  const showCut = (cut: string) => {
    const pic = p.cutImages?.[cut];
    if (pic) setImg(Math.max(0, tiles.indexOf(pic)));
  };
  const specs = Object.entries(p.specs ?? {});
  return (
    <div className="grid gap-6 md:grid-cols-[1fr_22rem] lg:grid-cols-[1fr_24rem]">
      <div className="min-w-0">
        <div className="rounded-2xl border border-stone-200 bg-white p-4">
          <ProductGallery product={p} index={img} onIndexChange={setImg} />
          <div className="mt-3">
            <Section title={t("Product Information")} open>{p.description}</Section>
            {p.info?.nutrition && <Section title={t("Nutritional Value")}>{p.info.nutrition}</Section>}
            {p.info?.served && <Section title={t("Best Served")}>{p.info.served}</Section>}
            {(specs.length > 0 || p.info?.storage) && (
              <Section title={t("Storage")}>
                {p.info?.storage && <p className="mb-2">{p.info.storage}</p>}
                <dl>
                  {specs.map(([k, v]) => (
                    <div key={k} className="flex justify-between gap-4 py-0.5">
                      <dt className="text-stone-500">{t(k)}</dt>
                      <dd className="text-right">{t(v)}</dd>
                    </div>
                  ))}
                </dl>
              </Section>
            )}
          </div>
        </div>
      </div>
      <aside className="h-fit min-w-0 rounded-2xl border border-stone-200 bg-white p-5 md:sticky md:top-24">
        <BuyPanel product={p} onCutChange={showCut} />
      </aside>
    </div>
  );
}

function Section({ title, open = false, children }: { title: string; open?: boolean; children: ReactNode }) {
  return (
    <details className="group border-b border-stone-100 py-3" open={open}>
      <summary className="flex cursor-pointer list-none items-center justify-between text-sm font-semibold">
        {title}
        <ChevronDown className="size-4 transition group-open:rotate-180" aria-hidden="true" />
      </summary>
      <div className="mt-2 text-sm text-stone-600">{children}</div>
    </details>
  );
}

/** Same-category products first, then best sellers from other categories (prototype "Often Bought With"). */
function OftenBoughtWith({ product }: { product: ProductDetail }) {
  const { t } = useI18n();
  const same = useProducts({ category: product.category, exclude: product.id, sort: "best", pageSize: 8 });
  const popular = useProducts({ sort: "best", inStock: true, pageSize: 12 });
  const seen = new Set<string>([product.id]);
  const list: ProductSummary[] = [];
  for (const p of [...(same.data?.items ?? []), ...(popular.data?.items ?? []).filter((x) => x.category !== product.category)]) {
    if (!seen.has(p.id) && list.length < 8) {
      seen.add(p.id);
      list.push(p);
    }
  }
  return (
    <div className="mt-4">
      <ProductCarousel title={t("Often Bought With")} products={list} loading={same.isPending} />
    </div>
  );
}

function ProductSkeleton() {
  return (
    <div className="mx-auto max-w-6xl px-4 py-5" aria-busy="true">
      <div className="skeleton mb-3 size-9 rounded-full" />
      <div className="grid gap-6 md:grid-cols-[1fr_22rem] lg:grid-cols-[1fr_24rem]">
        <div className="skeleton aspect-[16/10] rounded-2xl" />
        <div className="space-y-3 rounded-2xl border border-stone-200 p-5">
          <div className="skeleton h-6 w-3/4 rounded" />
          <div className="skeleton h-4 w-1/3 rounded" />
          <div className="skeleton h-7 w-1/2 rounded" />
          <div className="skeleton h-16 rounded-lg" />
          <div className="skeleton h-10 rounded-lg" />
        </div>
      </div>
    </div>
  );
}
