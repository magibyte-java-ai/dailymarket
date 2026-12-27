/* My Account menu (prototype account.js: NAV, accountHead, menuList). Used by the account layout (desktop side menu),
 * the mobile My Account page and the header account dropdown. */
import type { ComponentType } from "react";
import { Link, useLocation, useNavigate } from "react-router";
import { Bell, CreditCard, Gift, Globe, LogOut, MapPin, Package, Smile } from "lucide-react";
import { toast } from "sonner";
import { useAuth } from "@/auth/AuthProvider";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import "../i18n";

export type AccountSection = "orders" | "rewards" | "details" | "addresses" | "notifications" | "payment" | "language";

/** Menu items in the prototype's order. Payment Method and Language have no route of their own: /account?section=… */
export const ACCOUNT_NAV: { id: AccountSection; label: string; to: string; icon: ComponentType<{ className?: string }> }[] = [
  { id: "orders", label: "My Orders", to: "/account/orders", icon: Package },
  { id: "rewards", label: "My Rewards", to: "/account/rewards", icon: Gift },
  { id: "details", label: "My Details", to: "/account/profile", icon: Smile },
  { id: "addresses", label: "My Addresses", to: "/account/addresses", icon: MapPin },
  { id: "notifications", label: "Notifications", to: "/account/notifications", icon: Bell },
  { id: "payment", label: "Payment Method", to: "/account?section=payment", icon: CreditCard },
  { id: "language", label: "Language", to: "/account?section=language", icon: Globe },
];

/** Which menu item the current URL belongs to (My Orders for /account on desktop and for order pages). */
export function useActiveSection(): AccountSection | null {
  const { pathname, search } = useLocation();
  const section = new URLSearchParams(search).get("section");
  if (pathname === "/account" || pathname === "/account/") return section === "payment" || section === "language" ? section : "orders";
  if (pathname.startsWith("/account/orders") || pathname.startsWith("/account/claims")) return "orders";
  if (pathname.startsWith("/account/rewards")) return "rewards";
  if (pathname.startsWith("/account/profile") || pathname.startsWith("/account/privacy")) return "details";
  if (pathname.startsWith("/account/addresses")) return "addresses";
  if (pathname.startsWith("/account/notifications")) return "notifications";
  return null;
}

/** "My Account" + "Hey, <email>", or the guest "Log in to do more" box. */
export function AccountHead({ onNavigate }: { onNavigate?: () => void }) {
  const { t } = useI18n();
  const { user } = useAuth();
  const { pathname, search } = useLocation();
  if (user)
    return (
      <div className="px-4 pt-4">
        <p className="text-lg font-bold">{t("My Account")}</p>
        <p className="truncate text-sm text-stone-600">{t("Hey, {who}", { who: user.email || user.phone || user.name })}</p>
      </div>
    );
  const next = pathname === "/login" ? "" : `?next=${encodeURIComponent(pathname + search)}`;
  return (
    <div className="px-4 pt-4">
      <p className="text-lg font-bold">{t("My Account")}</p>
      <div className="mt-3 rounded-xl bg-amber-50/70 p-4">
        <p className="text-sm font-semibold">{t("Log in to do more")}:</p>
        <ul className="mt-1 list-disc pl-5 text-xs text-stone-600">
          <li>{t("Easily manage your orders")}</li>
          <li>{t("Track your orders and rewards")}</li>
          <li>{t("Create your shopping list and more")}</li>
        </ul>
        <Link to={`/login${next}`} onClick={onNavigate} className="btn btn-primary btn-block mt-3">{t("Log in or create account")}</Link>
      </div>
    </div>
  );
}

/** The menu list: guests get login links that come back to the page; customers get Log out at the end. */
export function AccountMenuList({ active, onNavigate }: { active?: AccountSection | null; onNavigate?: () => void }) {
  const { t } = useI18n();
  const { user, signOut } = useAuth();
  const navigate = useNavigate();
  const logout = async () => {
    onNavigate?.();
    await signOut();
    toast.success(t("You have been logged out."));
    navigate("/");
  };
  return (
    <ul className="divide-y divide-stone-100">
      {ACCOUNT_NAV.map(({ id, label, to, icon: Icon }) => (
        <li key={id}>
          <Link
            to={user ? to : `/login?next=${encodeURIComponent(to)}`}
            onClick={onNavigate}
            aria-current={active === id ? "page" : undefined}
            className={cn("flex items-center gap-3 px-4 py-3 text-sm font-medium", active === id ? "text-brand-700" : "hover:bg-stone-50")}
          >
            <Icon className="size-5 text-stone-600" />
            {t(label)}
          </Link>
        </li>
      ))}
      {user && (
        <li>
          <button type="button" onClick={() => void logout()} className="flex w-full items-center gap-3 px-4 py-3 text-sm font-medium hover:bg-stone-50">
            <LogOut className="size-5 text-stone-600" />
            {t("Log out")}
          </button>
        </li>
      )}
    </ul>
  );
}
