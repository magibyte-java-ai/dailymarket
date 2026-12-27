import { Suspense, useState } from "react";
import { Link, NavLink, Outlet } from "react-router";
import { LogOut, Menu } from "lucide-react";
import { DemoRoleBar } from "@/app/DemoRoleBar";
import { LanguageSwitcher } from "@/components/common/LanguageSwitcher";
import { LoadingBlock } from "@/components/common/states";
import { Sheet, SheetContent, SheetTitle } from "@/components/ui/sheet";
import { useAuth } from "@/auth/AuthProvider";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";

type NavItem = { to: string; label: string; icon: string; perm: string; end?: boolean };

/**
 * Admin navigation, in the prototype's order (shells.js SHELLS.admin.nav) with its emoji icons.
 * `perm` is the permission each page needs (admin-ops.js DM.adminPagePerm); items the staff role can't use are hidden
 * ("*" sees all). The prototype's "Vendors" placeholder page has no route yet.
 */
export const ADMIN_NAV: { section: string | null; items: NavItem[] }[] = [
  { section: null, items: [
    { to: "/admin", label: "Dashboard", icon: "📊", perm: "orders", end: true },
  ] },
  { section: "Sales", items: [
    { to: "/admin/orders", label: "Orders", icon: "📦", perm: "orders" },
    { to: "/admin/claims", label: "Problem reports", icon: "🛟", perm: "orders" },
    { to: "/admin/customers", label: "Customers", icon: "👥", perm: "customers" },
    { to: "/admin/reviews", label: "Reviews", icon: "⭐", perm: "customers" },
  ] },
  { section: "Catalogue", items: [
    { to: "/admin/products", label: "Products", icon: "🥫", perm: "catalog" },
    { to: "/admin/inventory", label: "Inventory", icon: "📋", perm: "catalog" },
    { to: "/admin/categories", label: "Categories", icon: "🗂️", perm: "catalog" },
    { to: "/admin/options", label: "Product Options", icon: "🔪", perm: "catalog" },
  ] },
  { section: "Marketing", items: [
    { to: "/admin/coupons", label: "Coupons", icon: "🏷️", perm: "marketing" },
    { to: "/admin/promotions", label: "Promotions", icon: "🔥", perm: "marketing" },
    { to: "/admin/banners", label: "Banners", icon: "🖼️", perm: "marketing" },
    { to: "/admin/reports", label: "Reports", icon: "📈", perm: "reports" },
  ] },
  { section: "Settings", items: [
    { to: "/admin/delivery", label: "Delivery", icon: "🚚", perm: "settings" },
    { to: "/admin/content", label: "Help & policies", icon: "📄", perm: "settings" },
    { to: "/admin/staff", label: "Staff & audit log", icon: "🔐", perm: "settings" },
    { to: "/admin/settings", label: "API settings", icon: "⚙️", perm: "settings" },
  ] },
];

export function AdminLayout() {
  const [open, setOpen] = useState(false);
  const { can, signOut } = useAuth();
  const { t } = useI18n();
  const nav = (
    <nav className="space-y-1 rounded-2xl border border-stone-200 bg-white p-3">
      {ADMIN_NAV.map((s) => {
        const items = s.items.filter((i) => can(i.perm));
        return (
          <div key={s.section ?? "top"} className="space-y-1">
            {s.section && <p className="px-3 pt-3 pb-1 text-[10px] font-bold tracking-wide text-stone-400 uppercase">{t(s.section)}</p>}
            {items.map(({ to, label, icon, end }) => (
              <NavLink
                key={to}
                to={to}
                end={end}
                onClick={() => setOpen(false)}
                className={({ isActive }) => cn("flex items-center gap-3 rounded-xl px-3 py-2 text-sm font-medium", isActive ? "bg-brand-50 text-brand-700" : "text-stone-700 hover:bg-stone-100")}
              >
                <span aria-hidden="true">{icon}</span>
                {t(label)}
              </NavLink>
            ))}
          </div>
        );
      })}
      <Link to="/" onClick={() => setOpen(false)} className="mt-4 block rounded-xl px-3 py-2 text-sm text-stone-500 hover:bg-stone-100">
        ← {t("Back to storefront")}
      </Link>
    </nav>
  );
  return (
    <div className="min-h-dvh bg-stone-50">
      <DemoRoleBar />
      {/* small screens: the sidebar opens as a sheet */}
      <div className="no-print flex items-center gap-2 border-b bg-white px-4 py-2 md:justify-end">
        <button className="btn btn-ghost px-2 md:hidden" onClick={() => setOpen(true)} aria-label={t("Menu")}>
          <Menu className="size-5" />
        </button>
        <div className="ml-auto flex items-center gap-2">
          <LanguageSwitcher compact />
          <button className="btn btn-ghost btn-sm" onClick={() => void signOut()}>
            <LogOut className="size-4" /> {t("Log out")}
          </button>
        </div>
      </div>
      <Sheet open={open} onOpenChange={setOpen}>
        <SheetContent side="left" className="w-64 overflow-y-auto bg-stone-50 p-3">
          <SheetTitle className="px-3 py-2 text-sm text-stone-500">{t("Admin & vendor console")}</SheetTitle>
          {nav}
        </SheetContent>
      </Sheet>
      <div className="mx-auto flex max-w-7xl gap-6 px-4 py-8">
        <aside className="hidden w-56 shrink-0 md:block print:hidden" aria-label={t("Admin & vendor console navigation")}>
          <div className="sticky top-6">{nav}</div>
        </aside>
        <section className="min-w-0 flex-1 space-y-6">
          <Suspense fallback={<LoadingBlock />}>
            <Outlet />
          </Suspense>
        </section>
      </div>
    </div>
  );
}
