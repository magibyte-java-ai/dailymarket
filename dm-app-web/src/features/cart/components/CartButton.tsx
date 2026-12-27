import { useState } from "react";
import { Link, useLocation } from "react-router";
import { Lock, ShoppingCart } from "lucide-react";
import { toast } from "sonner";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { useCart, useCartCount, useRemoveCartLine, useSelectCartLines, useSetLineSubstitution, useUpdateCartLine } from "../api";
import { CheckoutBar, EmptyCartMessage } from "./CheckoutBar";
import { shortName } from "../types";
import { CartLineItem } from "./CartLineItem";
import { FreeDeliveryBar } from "./FreeDeliveryBar";

/**
 * Header cart (desktop, like the prototype; phones use the tab bar): a pill with the item count that opens the
 * cart dropdown. Only the item list scrolls, so Checkout is always reachable.
 */
export function CartButton() {
  const { t } = useI18n();
  const count = useCartCount();
  const [open, setOpen] = useState(false);
  const { pathname } = useLocation();
  const [at, setAt] = useState(pathname);
  if (at !== pathname) {
    setAt(pathname);
    if (open) setOpen(false);
  }
  return (
    <div className="relative hidden md:block">
      <Popover open={open} onOpenChange={setOpen}>
        <PopoverTrigger asChild>
          {count ? (
            <button type="button" aria-label={t("Open cart, {n} items", { n: count })} className="flex h-9 items-center gap-1.5 rounded-full bg-brand-600 px-3 text-sm font-semibold text-white hover:bg-brand-700">
              <ShoppingCart className="size-4" />
              <span>{count}</span>
            </button>
          ) : (
            <button type="button" aria-label={t("Open cart")} className="relative flex size-10 items-center justify-center rounded-full text-stone-700 hover:bg-stone-100">
              <ShoppingCart className="size-5" />
            </button>
          )}
        </PopoverTrigger>
        <PopoverContent align="end" sideOffset={8} className="flex max-h-[calc(100vh-8rem)] w-[24rem] flex-col overflow-hidden rounded-xl border-stone-200 bg-white p-0 shadow-xl">
          <CartPanel />
        </PopoverContent>
      </Popover>
    </div>
  );
}

/** Dropdown body (prototype views/commerce.js cartPanel). */
function CartPanel() {
  const { t } = useI18n();
  const cart = useCart();
  const update = useUpdateCartLine();
  const remove = useRemoveCartLine();
  const select = useSelectCartLines();
  const sub = useSetLineSubstitution();
  const lines = cart.data?.lines ?? [];
  const totals = cart.data?.totals ?? null;

  const head = (
    <div className="flex shrink-0 items-start justify-between gap-3 border-b border-stone-100 px-4 py-3">
      <p className="font-bold">{t("My Cart")} <span className="text-sm font-normal text-stone-500">({lines.length})</span></p>
      <FreeDeliveryBar totals={totals} />
    </div>
  );
  if (cart.isLoading) return <>{head}<LoadingBlock /></>;
  if (!lines.length) return <>{head}<EmptyCartMessage /></>;

  return (
    <>
      {head}
      <ul className="min-h-0 flex-1 divide-y divide-stone-100 overflow-y-auto overscroll-contain px-4">
        {lines.map((l) => (
          <CartLineItem
            key={l.key}
            line={l}
            busy={remove.isPending && remove.variables === l.key}
            onQty={(qty) => update.mutate({ key: l.key, qty })}
            onRemove={() => remove.mutate(l.key, { onSuccess: () => toast.success(t("{name} removed.", { name: shortName(l.product.name) })) })}
            onToggle={(selected) => select.mutate({ keys: [l.key], selected })}
            onSubstitution={(s) => sub.mutate({ key: l.key, substitution: s })}
          />
        ))}
      </ul>
      <div className="shrink-0 space-y-2 border-t border-stone-100 bg-white px-4 py-3 text-sm shadow-[0_-4px_12px_-8px_rgba(0,0,0,0.15)]">
        <div className="flex justify-between"><span>{t("Subtotal")} ({totals?.itemCount ?? 0})</span><span className="font-semibold">{formatRM(totals?.subtotal ?? 0)}</span></div>
        <div className="flex justify-between text-xs text-stone-600"><span>{t("Delivery")}</span><span>{t("Calculated at checkout")}</span></div>
        <CheckoutBar totals={totals} />
        <div className="flex items-center justify-between text-xs">
          <Link to="/cart" className="font-semibold text-brand-700 hover:underline">{t("View full cart")}</Link>
          <span className="flex items-center gap-1 text-[11px] text-stone-500"><Lock className="size-3" /> {t("Secure payment")}</span>
        </div>
      </div>
    </>
  );
}
