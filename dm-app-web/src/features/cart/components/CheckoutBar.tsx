import { ShoppingCart } from "lucide-react";
import type { Totals } from "@/api/types";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { useStartCheckout } from "../useStartCheckout";

/** Checkout button with the items amount (subtotal − coupon discount), as in the prototype's checkoutBar(). */
export function CheckoutBar({ totals, disabled }: { totals: Totals | null; disabled?: boolean }) {
  const { t } = useI18n();
  const start = useStartCheckout();
  const off = disabled || !totals?.itemCount;
  return (
    <button type="button" disabled={off} onClick={start} className="btn btn-primary btn-lg btn-block justify-between">
      <span>{t("Checkout")}</span>
      <span>{formatRM(totals ? totals.subtotal - totals.discount : 0)}</span>
    </button>
  );
}

/** "Your shopping cart is empty." block. */
export function EmptyCartMessage() {
  const { t } = useI18n();
  return (
    <div className="px-4 py-10 text-center">
      <div className="mx-auto flex size-16 items-center justify-center rounded-full bg-stone-100 text-stone-500"><ShoppingCart className="size-8" /></div>
      <p className="mt-3 font-semibold">{t("Your shopping cart is empty.")}</p>
    </div>
  );
}
