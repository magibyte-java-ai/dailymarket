import { ErrorState } from "@/components/common/states";
import { useProducts } from "@/features/catalog/api";
import { ProductGrid, ProductGridSkeleton } from "@/features/catalog/components/ProductCard";
import { useTitle } from "@/features/catalog/useTitle";
import { useI18n } from "@/i18n";
import { useWishlist } from "../api";

/** Saved products, or "No saved items yet" with popular items (prototype catalog.js DM.views.wishlist). */
export function WishlistContent({ className = "mx-auto max-w-6xl px-4 py-5" }: { className?: string }) {
  const { t } = useI18n();
  useTitle(t("Wishlist"));
  const wishlist = useWishlist();
  const items = wishlist.data ?? [];
  const empty = !wishlist.isPending && !wishlist.isError && items.length === 0;
  const popular = useProducts({ sort: "best", inStock: true, pageSize: 5 }, { enabled: empty });

  return (
    <div className={className}>
      <h1 className="text-xl font-bold">{t("Wishlist")}</h1>
      {wishlist.isPending ? (
        <div className="mt-4"><ProductGridSkeleton count={5} /></div>
      ) : wishlist.isError ? (
        <ErrorState error={wishlist.error} onRetry={() => wishlist.refetch()} />
      ) : empty ? (
        <>
          <div className="mt-6 rounded-2xl bg-stone-50 p-8 text-center">
            <p className="text-4xl" aria-hidden="true">♡</p>
            <p className="mt-2 font-semibold">{t("No saved items yet")}</p>
            <p className="text-sm text-stone-600">{t("Tap the heart on any product to save it here.")}</p>
          </div>
          <p className="mt-8 text-sm text-stone-600">{t("These popular items might interest you.")}</p>
          <div className="mt-3">{popular.isPending ? <ProductGridSkeleton count={5} /> : <ProductGrid products={popular.data?.items ?? []} />}</div>
        </>
      ) : (
        <>
          <p className="mt-1 text-sm text-stone-600">{items.length} {t("saved items")}</p>
          <div className="mt-4"><ProductGrid products={items} /></div>
        </>
      )}
    </div>
  );
}

/** /wishlist : storefront page, open to guests (their list is kept on this device). */
export default function WishlistPage() {
  return <WishlistContent />;
}
