import { useEffect, useId, useRef, useState } from "react";
import { Link, useLocation } from "react-router";
import { ChevronDown, Gift, Store, Tag } from "lucide-react";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useCategories } from "../api";

/**
 * Header "Shop" menu (prototype app.js shopMenu): quick links (All products · Weekly Deals · New Arrival) and every
 * category with its subcategories and product counts. Closes on route change, outside click and Esc.
 */
export function CategoryNav() {
  const { t } = useI18n();
  const [open, setOpen] = useState(false);
  const { pathname, search } = useLocation();
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const menuId = useId();
  const { data: categories } = useCategories();

  useEffect(() => setOpen(false), [pathname, search]);
  useEffect(() => {
    if (!open) return;
    const onDown = (e: PointerEvent) => {
      if (!root.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        setOpen(false);
        button.current?.focus();
      }
    };
    document.addEventListener("pointerdown", onDown);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("pointerdown", onDown);
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);

  const quick: [string, string, typeof Store][] = [
    ["/shop", "All products", Store],
    ["/shop?cat=deals", "Weekly Deals", Tag],
    ["/shop?sort=latest", "New Arrival", Gift],
  ];

  return (
    <div className="relative" ref={root}>
      <button
        ref={button}
        type="button"
        onClick={() => setOpen((o) => !o)}
        aria-expanded={open}
        aria-haspopup="true"
        aria-controls={open ? menuId : undefined}
        className={cn("btn btn-ghost btn-sm gap-1 px-2 text-stone-800 md:h-10 md:px-3 md:text-sm", open && "bg-stone-100")}
      >
        <Store className="size-4" aria-hidden="true" />
        {t("Shop")}
        <ChevronDown className="size-3.5" aria-hidden="true" />
      </button>
      {open && (
        <div
          id={menuId}
          className="animate-in fade-in fixed inset-x-2 top-[4.5rem] z-50 max-h-[calc(100vh-6rem)] overflow-y-auto rounded-xl border border-stone-200 bg-white p-4 shadow-xl md:absolute md:inset-x-auto md:top-12 md:left-0 md:w-[min(56rem,calc(100vw-3rem))]"
          role="menu"
          aria-label={t("Shop by category")}
        >
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-stone-100 pb-3">
            <p className="text-sm font-bold">{t("Shop by category")}</p>
            <div className="flex flex-wrap gap-2">
              {quick.map(([to, label, Icon]) => (
                <Link key={to} to={to} className="btn btn-outline btn-sm" role="menuitem">
                  <Icon className="size-3.5" aria-hidden="true" />
                  {t(label)}
                </Link>
              ))}
            </div>
          </div>
          <div className="mt-3 grid gap-x-6 gap-y-4 sm:grid-cols-2 lg:grid-cols-3">
            {(categories ?? []).map((c) => {
              const n = c.subcategories.reduce((s, x) => s + (x.productCount ?? 0), 0);
              return (
                <div key={c.id} className="min-w-0">
                  <Link to={`/shop?cat=${encodeURIComponent(c.id)}`} className="group flex items-center gap-2 rounded-lg p-1 hover:bg-stone-50" role="menuitem">
                    {c.image ? (
                      <img src={c.image} alt="" className="size-9 shrink-0 rounded-lg object-cover" />
                    ) : (
                      <span className="flex size-9 shrink-0 items-center justify-center rounded-lg bg-stone-100 text-lg" aria-hidden="true">{c.emoji}</span>
                    )}
                    <span className="min-w-0">
                      <span className="block truncate text-sm font-bold group-hover:text-brand-700">{t(c.label)}</span>
                      <span className="block text-[11px] text-stone-500">{n} {t("Items")}</span>
                    </span>
                  </Link>
                  <ul className="mt-1 space-y-0.5 pl-12">
                    {c.subcategories.map((s) => (
                      <li key={s.id}>
                        <Link
                          to={`/shop?cat=${encodeURIComponent(c.id)}&sub=${encodeURIComponent(s.id)}`}
                          className="flex justify-between gap-2 rounded px-1 py-0.5 text-xs text-stone-600 hover:bg-stone-50 hover:text-brand-700"
                          role="menuitem"
                        >
                          <span className="truncate">{t(s.label)}</span>
                          <span className="text-stone-400">{s.productCount ?? 0}</span>
                        </Link>
                      </li>
                    ))}
                  </ul>
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
