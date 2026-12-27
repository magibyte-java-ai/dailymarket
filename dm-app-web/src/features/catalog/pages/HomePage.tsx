import { useState } from "react";
import { MapPin } from "lucide-react";
import { useAuth } from "@/auth/AuthProvider";
import { ErrorState } from "@/components/common/states";
import { useShopperLocation } from "@/features/delivery/api";
import { LocationDialog } from "@/features/delivery/components/LocationDialog";
import { useI18n } from "@/i18n";
import { storage } from "@/lib/storage";
import { useBanners, useCategories, useOrderAgainProducts, useProducts } from "../api";
import { BannerCarousel, BannerSkeleton } from "../components/BannerCarousel";
import { CategoryTiles, CategoryTilesSkeleton } from "../components/CategoryTiles";
import { ProductCarousel } from "../components/ProductCarousel";
import { useTitle } from "../useTitle";

const TIP_KEY = "dm.locationTipSeen";

/** Home (prototype views/home.js): location reminder, banner slider, category tiles, Weekly Deals / New Arrival / Order Again / Best sellers rows. */
export default function HomePage() {
  const { t } = useI18n();
  useTitle(null);
  const { isLoggedIn, isAdmin } = useAuth();
  const banners = useBanners();
  const categories = useCategories();
  const deals = useProducts({ deals: true, pageSize: 50 });
  const fresh = useProducts({ sort: "latest", pageSize: 50 });
  const again = useOrderAgainProducts(isLoggedIn && !isAdmin);
  const popular = useProducts({ sort: "best", inStock: true, pageSize: 10 });

  return (
    <div className="mx-auto max-w-6xl px-4 py-4">
      <h1 className="sr-only">DailyMarket</h1>
      <LocationReminder />
      {banners.isPending ? <BannerSkeleton /> : <BannerCarousel banners={banners.data ?? []} />}

      {categories.isPending ? (
        <CategoryTilesSkeleton />
      ) : categories.isError ? (
        <ErrorState error={categories.error} onRetry={() => categories.refetch()} />
      ) : (
        <CategoryTiles categories={categories.data} />
      )}

      <div className="-mx-4 mt-6 bg-stone-50 px-4 pt-1 pb-8 md:mx-0 md:rounded-2xl md:px-6">
        {deals.isError && fresh.isError ? (
          <ErrorState error={deals.error} onRetry={() => { void deals.refetch(); void fresh.refetch(); void popular.refetch(); }} />
        ) : (
          <>
            <ProductCarousel title={t("Weekly Deals")} products={deals.data?.items} loading={deals.isPending} seeAllHref="/shop?cat=deals" />
            <ProductCarousel title={t("New Arrival")} products={fresh.data?.items.filter((p) => p.isNew)} loading={fresh.isPending} seeAllHref="/shop?sort=latest" />
            {!!again.data?.length && <ProductCarousel title={t("Order Again")} products={again.data} seeAllHref="/account/orders" />}
            <ProductCarousel title={t("Best sellers")} products={popular.data?.items} loading={popular.isPending} seeAllHref="/shop" />
          </>
        )}
      </div>
    </div>
  );
}

/** "Set your delivery location." banner until a location is set or the shopper taps Not now. */
function LocationReminder() {
  const { t } = useI18n();
  const loc = useShopperLocation();
  const [seen, setSeen] = useState(() => storage.get<boolean>(TIP_KEY, false));
  const [open, setOpen] = useState(false);
  const dismiss = () => {
    storage.set(TIP_KEY, true);
    setSeen(true);
  };
  if (loc || seen) return <LocationDialog open={open} onOpenChange={setOpen} />;
  return (
    <>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3 rounded-xl bg-brand-50 px-4 py-3 text-sm text-brand-800" role="region" aria-label={t("Delivery location")}>
        <span className="flex items-center gap-2">
          <MapPin className="size-4 shrink-0" strokeWidth={1.7} aria-hidden="true" />
          <span>
            <strong>{t("Set your delivery location.")}</strong> {t("This helps us deliver your order faster from our nearest store.")}
          </span>
        </span>
        <span className="flex items-center gap-2">
          <button type="button" className="btn btn-primary btn-sm" onClick={() => setOpen(true)}>{t("Set")}</button>
          <button type="button" className="btn btn-ghost btn-sm" onClick={dismiss}>{t("Not now")}</button>
        </span>
      </div>
      <LocationDialog open={open} onOpenChange={setOpen} />
    </>
  );
}
