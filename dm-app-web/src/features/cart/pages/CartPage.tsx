import { useEffect } from "react";
import { Link } from "react-router";
import { Check, ChevronLeft, Lock, TriangleAlert } from "lucide-react";
import { toast } from "sonner";
import type { Cart } from "@/api/types";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { useProducts } from "@/features/catalog/api";
import { ProductCard } from "@/features/catalog/components/ProductCard";
import { ProductCarousel } from "@/features/catalog/components/ProductCarousel";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import {
  useCart,
  useClearCart,
  useRemoveCartLine,
  useSelectCartLines,
  useSetLineSubstitution,
  useSetSubstitutionDefault,
  useUpdateCartLine,
} from "../api";
import { CartLineItem } from "../components/CartLineItem";
import { CheckoutBar, EmptyCartMessage } from "../components/CheckoutBar";
import { FreeDeliveryBar } from "../components/FreeDeliveryBar";
import { SubstitutionDefault } from "../components/SubstitutionDefault";
import { PaymentLogos, WeightHoldNote } from "../components/TotalsList";
import { shortName } from "../types";

/** Popular items (most reviewed, in stock), like the prototype's popularProducts(). */
function usePopular(n: number, enabled = true) {
  const q = useProducts({ sort: "best", inStock: true, pageSize: n }, { enabled });
  return q.data?.items ?? [];
}

/** Cart page (prototype views/commerce.js cartPage). */
export default function CartPage() {
  const { t } = useI18n();
  const cart = useCart();
  useEffect(() => {
    document.title = `${t("My Cart")} | DailyMarket`;
  }, [t]);

  return (
    <div className="mx-auto max-w-6xl px-4 py-5">
      {cart.isLoading ? (
        <LoadingBlock label={t("Loading your cart…")} />
      ) : cart.isError && !cart.data ? (
        <ErrorState error={cart.error} onRetry={() => void cart.refetch()} />
      ) : cart.data && cart.data.lines.length ? (
        <CartBody cart={cart.data} />
      ) : (
        <EmptyCart freeOver={cart.data?.totals?.freeOver} />
      )}
    </div>
  );
}

function EmptyCart({ freeOver }: { freeOver?: number | null }) {
  const { t } = useI18n();
  const popular = usePopular(5);
  return (
    <>
      <div className="flex items-start justify-between">
        <h1 className="text-xl font-bold">{t("My Cart")}</h1>
        <p className="text-[11px] text-stone-500">{t("Free Delivery over {x}", { x: formatRM(freeOver || 168) })}</p>
      </div>
      <EmptyCartMessage />
      {popular.length > 0 && (
        <>
          <p className="text-sm text-stone-600">{t("These popular items might interest you.")}</p>
          <div className="mt-3 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-5">
            {popular.map((p) => <ProductCard key={p.id} product={p} />)}
          </div>
        </>
      )}
    </>
  );
}

export function CartBody({ cart }: { cart: Cart }) {
  const { t } = useI18n();
  const update = useUpdateCartLine();
  const remove = useRemoveCartLine();
  const select = useSelectCartLines();
  const clear = useClearCart();
  const sub = useSetLineSubstitution();
  const subDefault = useSetSubstitutionDefault();
  const popular = usePopular(8);

  const lines = cart.lines;
  const all = lines.length > 0 && lines.every((l) => l.selected);
  const totals = cart.totals;
  const also = popular.filter((p) => !lines.some((l) => l.productId === p.id)).slice(0, 6);

  return (
    <div className="grid gap-6 lg:grid-cols-[1fr_22rem]">
      <section aria-labelledby="cart-title" className="min-w-0 pb-24 lg:pb-0">
        <div className="flex items-start justify-between gap-3">
          <h1 id="cart-title" className="text-xl font-bold">{t("My Cart")}</h1>
          <FreeDeliveryBar totals={totals} />
        </div>

        {!!cart.warnings?.length && (
          <div role="alert" className="mt-3 flex gap-2 rounded-xl border border-amber-200 bg-amber-50 p-3 text-xs text-amber-900">
            <TriangleAlert className="mt-0.5 size-4 shrink-0" />
            <ul className="space-y-0.5">{cart.warnings.map((w) => <li key={w}>{w}</li>)}</ul>
          </div>
        )}

        <div className="mt-3 flex items-center justify-between border-b border-stone-100 pb-2 text-xs">
          <button type="button" onClick={() => select.mutate({ all: true, selected: !all })} aria-pressed={all} className="flex items-center gap-2 font-semibold">
            <span className={cn("flex size-4 items-center justify-center rounded-full", all ? "bg-brand-600 text-white" : "ring-1 ring-stone-300")}>{all && <Check className="size-3" />}</span>
            {t("Select all")} ({lines.length})
          </button>
          <button type="button" className="text-stone-500 hover:text-rose-600" onClick={() => clear.mutate()}>{t("Clear cart")}</button>
        </div>

        <ul className="divide-y divide-stone-100">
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

        <SubstitutionDefault value={cart.substitutionDefault ?? "similar"} onChange={(s) => subDefault.mutate(s)} disabled={subDefault.isPending} />
        {also.length > 0 && <div className="mt-2"><ProductCarousel title={t("You may also like")} products={also} /></div>}
      </section>

      <aside className="h-fit space-y-2 rounded-2xl border border-stone-200 p-4 text-sm lg:sticky lg:top-24" aria-label={t("Order Summary")}>
        {totals ? (
          <>
            <div className="flex justify-between"><span>{t("Subtotal")} ({t("{n} items", { n: totals.itemCount })})</span><span className="font-semibold">{formatRM(totals.subtotal)}</span></div>
            {totals.promotions.map((p) => (
              <div key={p.id} className="flex justify-between text-brand-700"><span>🔥 {p.name}</span><span>− {formatRM(p.amount)}</span></div>
            ))}
            {totals.sst > 0 && (
              <div className="flex justify-between text-stone-600"><span>SST {Math.round((totals.taxRate ?? 0.05) * 100)}% ({t("taxable items")})</span><span>{formatRM(totals.sst)}</span></div>
            )}
            <WeightHoldNote totals={totals} />
          </>
        ) : (
          <p role="status" className="rounded-lg bg-stone-50 p-3 text-xs text-stone-600">{t("Totals are unavailable right now. You can still review your items.")}</p>
        )}
        <div className="flex justify-between text-stone-600"><span>{t("Delivery")}</span><span>{t("Calculated at checkout")}</span></div>
        <p className="flex items-center justify-center gap-1 pt-1 text-[11px] text-stone-500"><Lock className="size-3" /> {t("Secure payment")}</p>
        <PaymentLogos />
        {/* phones / tablets: pinned to the bottom (above the tab bar on phones); desktop: in the summary box */}
        <div className="fixed inset-x-0 bottom-16 z-30 border-t border-stone-100 bg-white p-3 shadow-[0_-4px_12px_-8px_rgba(0,0,0,0.2)] md:bottom-0 lg:static lg:border-0 lg:p-0 lg:shadow-none">
          <CheckoutBar totals={totals} />
        </div>
        <Link to="/shop" className="block pt-1 text-center text-xs font-semibold text-brand-700 hover:underline">
          <ChevronLeft className="inline size-3" /> {t("Continue shopping")}
        </Link>
      </aside>
    </div>
  );
}
