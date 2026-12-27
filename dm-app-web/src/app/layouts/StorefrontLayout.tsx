import { Suspense } from "react";
import { Link, NavLink, Outlet, ScrollRestoration, useLocation } from "react-router";
import { WHATSAPP_URL } from "@/lib/config";
import { DemoRoleBar, isMockMode } from "@/app/DemoRoleBar";
import { Heart, Package, Search, ShoppingCart, Store, User } from "lucide-react";
import { useAuth } from "@/auth/AuthProvider";
import { LanguageSwitcher } from "@/components/common/LanguageSwitcher";
import { LoadingBlock } from "@/components/common/states";
import { NotificationsBell } from "@/features/account/components/NotificationsBell";
import { AccountMenu } from "@/features/auth/components/AccountMenu";
import { useCartCount } from "@/features/cart/api";
import { CartButton } from "@/features/cart/components/CartButton";
import { CategoryNav } from "@/features/catalog/components/CategoryNav";
import { SearchBox } from "@/features/catalog/components/SearchBox";
import { CookieConsentBanner } from "@/features/account/components/CookieConsentBanner";
import { LocationButton } from "@/features/delivery/components/LocationButton";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";

/**
 * Storefront chrome (prototype app.js): header (logo + location, Shop menu, search, wishlist, cart, language,
 * notifications, account / Log in), footer, mobile tab bar (Home · Search · Cart · Wishlist · Account).
 */
export function StorefrontLayout() {
  const { pathname } = useLocation();
  // like the prototype: the WhatsApp button is hidden on the cart and checkout pages
  const showWhatsApp = !/^\/(cart|checkout)/.test(pathname);
  return (
    <div className="flex min-h-dvh flex-col bg-white">
      <a href="#main" className="sr-only focus:not-sr-only focus:fixed focus:top-2 focus:left-2 focus:z-[90] focus:rounded-md focus:bg-white focus:px-3 focus:py-2">
        Skip to content
      </a>
      <DemoRoleBar />
      <SiteHeader />

      <main id="main" tabIndex={-1} className="flex-1 pb-20 md:pb-0">
        <Suspense fallback={<LoadingBlock />}>
          <Outlet />
        </Suspense>
      </main>

      <Footer />
      <MobileTabBar />
      {showWhatsApp && (
        <a
          href={WHATSAPP_URL}
          target="_blank"
          rel="noopener"
          aria-label="Chat with us on WhatsApp"
          className="no-print fixed right-4 bottom-20 z-30 flex size-12 items-center justify-center rounded-full bg-white text-emerald-500 shadow-lg ring-1 ring-stone-200 hover:text-emerald-600 md:bottom-6"
        >
          <svg viewBox="0 0 24 24" className="size-7" fill="currentColor" aria-hidden="true">
            <path d="M12.04 2C6.58 2 2.13 6.45 2.13 11.91c0 1.75.46 3.45 1.32 4.95L2.05 22l5.25-1.38a9.9 9.9 0 0 0 4.74 1.21c5.46 0 9.91-4.45 9.91-9.91C21.95 6.45 17.5 2 12.04 2Zm0 18.15a8.2 8.2 0 0 1-4.19-1.15l-.3-.18-3.12.82.83-3.04-.2-.31a8.2 8.2 0 0 1-1.26-4.38c0-4.54 3.7-8.24 8.24-8.24 4.54 0 8.24 3.7 8.24 8.24 0 4.54-3.7 8.24-8.24 8.24Zm4.52-6.16c-.25-.12-1.47-.72-1.69-.81-.23-.08-.39-.12-.56.12-.17.25-.64.81-.78.97-.14.17-.29.19-.54.06-.25-.12-1.05-.39-1.99-1.23-.74-.66-1.23-1.47-1.38-1.72-.14-.25-.02-.38.11-.51.11-.11.25-.29.37-.43.12-.14.17-.25.25-.41.08-.17.04-.31-.02-.43-.06-.12-.56-1.34-.76-1.84-.2-.48-.41-.42-.56-.43h-.48c-.17 0-.43.06-.66.31-.23.25-.87.85-.87 2.07 0 1.22.89 2.4 1.01 2.56.12.17 1.75 2.67 4.23 3.74.59.26 1.05.41 1.41.52.59.19 1.13.16 1.56.1.48-.07 1.47-.6 1.67-1.18.21-.58.21-1.07.14-1.18-.06-.1-.22-.16-.47-.29Z" />
          </svg>
        </a>
      )}
      <CookieConsentBanner />
      <ScrollRestoration />
    </div>
  );
}

const iconBtn = "relative flex size-10 items-center justify-center rounded-full text-stone-700 hover:bg-stone-100";

function SiteHeader() {
  const { t } = useI18n();
  const { user, isAdmin } = useAuth();
  const { pathname, search } = useLocation();
  const loginHref = pathname === "/login" ? "/login" : `/login?next=${encodeURIComponent(pathname + search)}`;
  return (
    <header className="sticky top-0 z-40 border-b border-stone-100 bg-white">
      <div className="mx-auto flex max-w-6xl items-center gap-3 px-4 py-3">
        <div className="min-w-0 shrink-0">
          <Link to="/" className="text-xl font-extrabold tracking-tight text-brand-600">
            Daily<span className="text-brand-700">Market</span>
          </Link>
          <div className="-ml-1.5 md:-ml-2">
            <LocationButton />
          </div>
        </div>
        {/* Shop menu: every category and subcategory */}
        <CategoryNav />
        <SearchBox className="mx-auto hidden w-full max-w-md md:block" />
        <div className="ml-auto flex items-center gap-1 md:ml-0">
          <Link to="/wishlist" aria-label={t("Wishlist")} className={cn(iconBtn, "hidden md:flex")}>
            <Heart className="size-5" strokeWidth={1.7} />
          </Link>
          <div className="hidden md:block">
            <CartButton />
          </div>
          <LanguageSwitcher compact />
          {user && !isAdmin && <NotificationsBell />}
          {user ? (
            <div className="hidden md:block">
              <AccountMenu />
            </div>
          ) : (
            <>
              <Link to={loginHref} aria-label={t("My Account")} className={cn(iconBtn, "hidden md:flex")}>
                <User className="size-5" strokeWidth={1.7} />
              </Link>
              <Link to={loginHref} className="btn btn-outline btn-sm ml-1">{t("Log in")}</Link>
            </>
          )}
        </div>
      </div>
    </header>
  );
}

function Footer() {
  const { t } = useI18n();
  const link = (label: string, to = "/contact") => (
    <Link key={label} to={to} className="text-brand-700 hover:underline">{t(label)}</Link>
  );
  return (
    <footer className="border-t border-stone-100 bg-stone-50">
      <div className="mx-auto max-w-6xl space-y-5 px-4 py-8 text-sm">
        <div className="flex flex-wrap gap-2">
          <Link to="/contact" className="btn btn-outline">{t("Contact us")}</Link>
          <Link to="/track" className="btn btn-outline">
            <Package className="size-4" aria-hidden="true" /> {t("Track order")}
          </Link>
        </div>
        <div>
          <p className="font-semibold">{t("Get to Know Us")}</p>
          <p className="mt-1 flex flex-wrap gap-x-5 gap-y-1">{[link("About Us", "/pages/about"), link("Careers", "/pages/careers"), link("Blog")]}</p>
        </div>
        <div>
          <p className="font-semibold">{t("Help")}</p>
          <p className="mt-1 flex flex-wrap gap-x-5 gap-y-1">{[link("Help centre", "/help"), link("Track order", "/track"), link("Contact us", "/contact")]}</p>
        </div>
        <div>
          <p className="font-semibold">{t("Legal")}</p>
          <p className="mt-1 flex flex-wrap gap-x-5 gap-y-1">
            {[link("Privacy policy", "/pages/privacy"), link("Terms of use", "/pages/terms"), link("Returns & Refunds", "/pages/returns"), link("Delivery policy", "/pages/delivery")]}
          </p>
        </div>
        <p className="text-xs text-stone-500">
          {t("Copyright DailyMarket")}
          {isMockMode ? " · Clickable prototype with dummy data" : ""}
        </p>
      </div>
    </footer>
  );
}

function MobileTabBar() {
  const { t } = useI18n();
  const { pathname } = useLocation();
  const count = useCartCount();
  const tab = "flex flex-1 flex-col items-center gap-0.5 py-2 text-[10px] font-medium";
  const tone = (active: boolean) => (active ? "text-brand-600" : "text-stone-500");
  return (
    <nav className="fixed inset-x-0 bottom-0 z-40 border-t border-stone-200 bg-white pb-[env(safe-area-inset-bottom)] md:hidden" aria-label="Mobile">
      <div className="flex">
        <NavLink to="/" end aria-label={t("Home")} className={({ isActive }) => cn(tab, tone(isActive))}>
          <Store className="size-5" strokeWidth={1.7} aria-hidden="true" />
          <span>{t("Home")}</span>
        </NavLink>
        <Link to="/search" aria-label={t("Search")} aria-current={pathname === "/search" || pathname === "/shop" ? "page" : undefined} className={cn(tab, tone(pathname === "/search" || pathname === "/shop"))}>
          <Search className="size-5" strokeWidth={1.7} aria-hidden="true" />
          <span>{t("Search")}</span>
        </Link>
        <NavLink to="/cart" aria-label={`${t("Cart")}, ${count} items`} className={({ isActive }) => cn("flex flex-1 flex-col items-center justify-center gap-0.5 py-2 text-[10px] font-medium", tone(isActive))}>
          {count ? (
            <span className="flex items-center gap-1 rounded-full bg-brand-600 px-2.5 py-1 text-xs font-semibold text-white">
              <ShoppingCart className="size-4" strokeWidth={1.7} aria-hidden="true" />
              {count}
            </span>
          ) : (
            <>
              <ShoppingCart className="size-5" strokeWidth={1.7} aria-hidden="true" />
              <span>{t("Cart")}</span>
            </>
          )}
        </NavLink>
        <NavLink to="/wishlist" aria-label={t("Wishlist")} className={({ isActive }) => cn(tab, tone(isActive))}>
          <Heart className="size-5" strokeWidth={1.7} aria-hidden="true" />
          <span>{t("Wishlist")}</span>
        </NavLink>
        <NavLink to="/account" aria-label={t("Account")} className={({ isActive }) => cn(tab, tone(isActive))}>
          <User className="size-5" strokeWidth={1.7} aria-hidden="true" />
          <span>{t("Account")}</span>
        </NavLink>
      </div>
    </nav>
  );
}
