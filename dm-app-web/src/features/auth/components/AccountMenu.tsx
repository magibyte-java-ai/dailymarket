import { useState } from "react";
import { Link, useNavigate } from "react-router";
import { LayoutDashboard, LogOut, User } from "lucide-react";
import { toast } from "sonner";
import { useAuth } from "@/auth/AuthProvider";
import { DropdownMenu, DropdownMenuContent, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { AccountHead, AccountMenuList, useActiveSection } from "@/features/account/components/AccountNav";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import "../i18n";

/**
 * Header account icon (prototype app.js "My account" + account.js accountMenu): opens My Account · Hey, e-mail and the
 * account menu (My Orders … Language, Log out). Guests get the "Log in to do more" box. Staff get the back office.
 * The header shows the bell and, for guests, the "Log in" button itself.
 */
export function AccountMenu() {
  const { t } = useI18n();
  const { user, isAdmin, signOut } = useAuth();
  const navigate = useNavigate();
  const active = useActiveSection();
  const [open, setOpen] = useState(false);
  const close = () => setOpen(false);

  const staffLogout = async () => {
    close();
    await signOut();
    toast.success(t("You have been logged out."));
    navigate("/");
  };

  return (
    <DropdownMenu open={open} onOpenChange={setOpen}>
      <DropdownMenuTrigger className="relative flex size-10 items-center justify-center rounded-full text-stone-700 hover:bg-stone-100" aria-label={t("My account")}>
        <User className={cn("size-5", user && "text-brand-600")} strokeWidth={1.7} />
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-72 rounded-xl p-0">
        {isAdmin && user ? (
          <div className="pb-2">
            <div className="px-4 pt-4">
              <p className="text-lg font-bold">{user.name || t("Back office")}</p>
              <p className="truncate text-sm text-stone-600">{user.email}</p>
            </div>
            <ul className="mt-2 divide-y divide-stone-100">
              <li>
                <Link to="/admin" onClick={close} className="flex items-center gap-3 px-4 py-3 text-sm font-medium hover:bg-stone-50">
                  <LayoutDashboard className="size-5 text-stone-600" /> {t("Back office")}
                </Link>
              </li>
              <li>
                <button type="button" onClick={() => void staffLogout()} className="flex w-full items-center gap-3 px-4 py-3 text-sm font-medium hover:bg-stone-50">
                  <LogOut className="size-5 text-stone-600" /> {t("Log out")}
                </button>
              </li>
            </ul>
          </div>
        ) : (
          <>
            <AccountHead onNavigate={close} />
            <div className="mt-2 pb-2">
              <AccountMenuList active={active} onNavigate={close} />
            </div>
          </>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
