import { Link, useSearchParams } from "react-router";
import { EmptyState, ErrorState } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useCategories, useInfiniteProducts } from "../api";
import { ProductGridSkeleton } from "../components/ProductCard";
import { ProductFeed } from "../components/ProductFeed";
import { SortMenu } from "../components/SortMenu";
import { isSortId, type SortId } from "../lib";
import { useTitle } from "../useTitle";

/** Like the prototype's feed: 10 products, then 10 more as you scroll. */
const PAGE_SIZE = 10;

/** /shop?cat=&sub=&sort=&inStock=1 : category tabs, subcategory pills, sort, in-stock filter, infinite grid. */
export default function ShopPage() {
  const { t } = useI18n();
  const [params, setParams] = useSearchParams();
  const cat = params.get("cat") ?? "";
  const sub = params.get("sub") ?? "";
  const sortParam = params.get("sort");
  const sort: SortId = isSortId(sortParam) ? sortParam : "best";
  const inStock = params.get("inStock") === "1";

  const categories = useCategories();
  const category = categories.data?.find((c) => c.id === cat);
  const feed = useInfiniteProducts({
    category: cat === "deals" ? undefined : cat || undefined,
    deals: cat === "deals" || undefined,
    subcategory: category && sub ? sub : undefined,
    sort,
    inStock: inStock || undefined,
    pageSize: PAGE_SIZE,
  });

  const title = cat === "deals" ? t("Weekly Deals") : category ? t(category.label) : t("All products");
  useTitle(title);

  const update = (patch: Record<string, string | null>) => {
    const next = new URLSearchParams(params);
    for (const [k, v] of Object.entries(patch)) {
      if (v) next.set(k, v);
      else next.delete(k);
    }
    setParams(next, { replace: true });
  };
  const hrefFor = (patch: Record<string, string | null>) => {
    const next = new URLSearchParams();
    const merged = { cat, sub, sort: sort === "best" ? "" : sort, inStock: inStock ? "1" : "", ...patch };
    for (const [k, v] of Object.entries(merged)) if (v) next.set(k, v);
    const s = next.toString();
    return `/shop${s ? `?${s}` : ""}`;
  };

  const tabs = [{ id: "deals", label: t("Deals") }, ...(categories.data ?? []).map((c) => ({ id: c.id, label: t(c.label) }))];
  const total = feed.data?.pages[0]?.meta.total ?? 0;

  return (
    <div className="mx-auto max-w-6xl px-4 py-5">
      <h1 className="sr-only">{title}</h1>
      <nav aria-label={t("Categories")} className="no-scrollbar -mx-4 flex gap-5 overflow-x-auto border-b border-stone-100 px-4 md:mx-0 md:px-0">
        {tabs.map((tb) => {
          const on = tb.id === cat;
          return (
            <Link
              key={tb.id}
              to={`/shop?cat=${encodeURIComponent(tb.id)}`}
              aria-current={on ? "page" : undefined}
              className={cn("border-b-2 pb-2 text-sm whitespace-nowrap", on ? "border-brand-600 font-bold text-brand-700" : "border-transparent text-stone-600 hover:text-stone-900")}
            >
              {tb.label}
            </Link>
          );
        })}
      </nav>

      {category && (
        <div className="no-scrollbar mt-3 flex gap-2 overflow-x-auto" role="group" aria-label={t("{cat} subcategories", { cat: t(category.label) })}>
          {[{ id: "", label: t("All {cat}", { cat: t(category.label).toLowerCase() }), productCount: undefined as number | undefined }, ...category.subcategories].map((s) => {
            const on = s.id === sub;
            return (
              <Link
                key={s.id || "all"}
                to={hrefFor({ sub: s.id || null })}
                aria-current={on ? "true" : undefined}
                className={cn("rounded-full px-3.5 py-1.5 text-xs font-semibold whitespace-nowrap", on ? "bg-brand-600 text-white" : "border border-stone-300 text-stone-700 hover:border-brand-600")}
              >
                {t(s.label)}
                {s.productCount != null && <span className={cn("ml-1", on ? "text-white/80" : "text-stone-400")}>{s.productCount}</span>}
              </Link>
            );
          })}
        </div>
      )}

      <div className="mt-4 flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm text-stone-600" aria-live="polite">
          {feed.isPending ? " " : `${total} ${t("Items")}`}
        </p>
        <div className="flex items-center gap-2">
          <label className="flex cursor-pointer items-center gap-2 rounded-lg px-2 py-1 text-sm hover:bg-stone-100">
            <input type="checkbox" className="size-4 accent-brand-600" checked={inStock} onChange={(e) => update({ inStock: e.target.checked ? "1" : null })} />
            {t("In stock only")}
          </label>
          <SortMenu value={sort} onChange={(s) => update({ sort: s === "best" ? null : s })} />
        </div>
      </div>

      <div className="mt-3">
        {feed.isPending ? (
          <ProductGridSkeleton />
        ) : feed.isError ? (
          <ErrorState error={feed.error} onRetry={() => feed.refetch()} />
        ) : total === 0 ? (
          <EmptyState
            title={t("No products here yet")}
            text={inStock ? t("Nothing in stock right now. Try showing all items.") : t("Try another category.")}
            action={
              inStock ? (
                <button type="button" className="btn btn-primary" onClick={() => update({ inStock: null })}>{t("Show all items")}</button>
              ) : (
                <Link to="/shop" className="btn btn-primary">{t("All products")}</Link>
              )
            }
          />
        ) : (
          <ProductFeed query={feed} />
        )}
      </div>
    </div>
  );
}
