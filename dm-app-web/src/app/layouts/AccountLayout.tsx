import { Suspense } from "react";
import { Outlet } from "react-router";
import { LoadingBlock } from "@/components/common/states";
import { AccountHead, AccountMenuList, useActiveSection } from "@/features/account/components/AccountNav";

/**
 * My Account (prototype account.js desktopLayout): side menu on desktop (My Account · Hey, e-mail · menu),
 * the page in a grey panel. On mobile the menu is its own page (/account) and each page has a back arrow.
 */
export function AccountLayout() {
  const active = useActiveSection();
  return (
    <div className="mx-auto max-w-6xl px-4 py-4 md:py-6">
      <div className="md:grid md:grid-cols-[15rem_1fr] md:gap-6">
        <aside className="hidden md:block">
          <AccountHead />
          <div className="mt-3">
            <AccountMenuList active={active} />
          </div>
        </aside>
        <section aria-labelledby="acct-t" className="min-w-0 md:rounded-2xl md:bg-stone-50 md:p-5">
          <Suspense fallback={<LoadingBlock />}>
            <Outlet />
          </Suspense>
        </section>
      </div>
    </div>
  );
}
