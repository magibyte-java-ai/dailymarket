import { Link } from "react-router";
import { ChevronDown, Lock } from "lucide-react";
import { toast } from "sonner";
import type { Cart } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import { ProductImage, Spinner } from "@/components/common/states";
import { usePoints, useWallet } from "@/features/account/api";
import { useRemoveCartLine, useUpdateCartLine } from "@/features/cart/api";
import { OptionTags } from "@/features/cart/components/CartLineItem";
import { PromoCodeField } from "@/features/cart/components/PromoDialog";
import { QtyStepper } from "@/features/cart/components/QtyStepper";
import { PaymentLogos, TotalsList } from "@/features/cart/components/TotalsList";
import { editHref, shortName } from "@/features/cart/types";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { useApplyRewards } from "../api";

/** Order summary (prototype views/checkout.js summary()): items (qty / edit / remove), promo code, totals, points / wallet. */
export function OrderSummary({ cart, methodLabel, loading }: { cart: Cart | undefined; methodLabel: string; loading: boolean }) {
  const { t } = useI18n();
  const update = useUpdateCartLine();
  const remove = useRemoveCartLine();
  const lines = (cart?.lines ?? []).filter((l) => l.selected);
  const totals = cart?.totals;
  return (
    <aside id="co-summary" className="h-fit scroll-mt-24 rounded-2xl border border-stone-200 p-4 lg:sticky lg:top-24" aria-labelledby="sum-t">
      <div className="flex items-baseline justify-between">
        <h2 id="sum-t" className="font-bold">{t("Order Summary")}</h2>
        <Link to="/cart" className="text-xs font-semibold text-brand-700 hover:underline">{t("Edit cart")}</Link>
      </div>
      {!cart ? (
        <div className="flex justify-center py-8"><Spinner /></div>
      ) : (
        <>
          <details className="group mt-2 border-b border-stone-100 pb-2" open={lines.length <= 4}>
            <summary className="flex cursor-pointer list-none items-center justify-between py-1 text-sm">
              {t(lines.length === 1 ? "{n} item in this order" : "{n} items in this order", { n: lines.length })}
              <span className="transition group-open:rotate-180"><ChevronDown className="size-4" /></span>
            </summary>
            <ul className="max-h-[45vh] divide-y divide-stone-100 overflow-y-auto overscroll-contain pr-1">
              {lines.map((l) => {
                const name = shortName(l.product.name);
                return (
                  <li key={l.key} className="flex gap-2 py-2">
                    <ProductImage src={l.product.image} emoji={l.product.emoji} alt="" className="size-12 shrink-0 rounded-lg border border-stone-100 bg-white p-1 text-2xl" />
                    <div className="min-w-0 flex-1 text-xs">
                      <div className="flex items-start justify-between gap-2">
                        <p className="truncate text-sm font-semibold">{name}</p>
                        <span className="shrink-0 font-semibold">{formatRM(l.lineTotal)}</span>
                      </div>
                      <p className="text-[11px] text-stone-500">{l.product.variantLabel}</p>
                      <OptionTags line={l} />
                      <div className="mt-1.5 flex items-center justify-between">
                        <QtyStepper qty={l.qty} max={l.product.maxQty ?? 10} name={name} minOne onChange={(qty) => update.mutate({ key: l.key, qty })} />
                        <span className="flex gap-3 text-[11px] font-semibold">
                          {l.product.canEdit && <Link to={editHref(l, "checkout")} className="text-brand-700 hover:underline">{t("Edit")}</Link>}
                          <button
                            type="button"
                            className="text-stone-500 hover:text-rose-600"
                            onClick={() => remove.mutate(l.key, { onSuccess: () => toast.success(t("{name} removed.", { name })) })}
                          >
                            {t("Remove")}
                          </button>
                        </span>
                      </div>
                    </div>
                  </li>
                );
              })}
            </ul>
          </details>
          <div className="mt-3"><PromoCodeField cart={cart} /></div>
          {!!cart.warnings?.length && (
            <ul role="alert" className="mt-2 space-y-0.5 rounded-lg bg-amber-50 px-3 py-2 text-[11px] text-amber-900">
              {cart.warnings.map((w) => <li key={w}>{w}</li>)}
            </ul>
          )}
          {totals ? (
            <div className={loading ? "opacity-60 transition-opacity" : undefined} aria-busy={loading}>
              <TotalsList className="mt-3" totals={totals} methodLabel={methodLabel} />
            </div>
          ) : (
            <p className="mt-3 rounded-lg bg-stone-50 p-3 text-xs text-stone-600">{t("Totals are unavailable right now. Please try again shortly.")}</p>
          )}
          <RewardsToggles cart={cart} />
        </>
      )}
      <p className="mt-3 flex items-center justify-center gap-1 text-[11px] text-stone-500"><Lock className="size-3" /> {t("All transactions are secure and encrypted")}</p>
      <PaymentLogos className="mt-2" />
    </aside>
  );
}

function RewardsToggles({ cart }: { cart: Cart }) {
  const { t } = useI18n();
  const { isLoggedIn, isAdmin } = useAuth();
  if (!isLoggedIn || isAdmin)
    return (
      <p className="mt-3 rounded-lg bg-stone-50 px-3 py-2 text-[11px] text-stone-600">
        {t("Log in to earn {n} points on this order and use your wallet credit.", { n: cart.totals?.pointsToEarn ?? 0 })}
      </p>
    );
  return <CustomerRewards cart={cart} />;
}

/** "Use points" (from 500) and "Use wallet" (prototype rewardsToggles()). */
function CustomerRewards({ cart }: { cart: Cart }) {
  const { t } = useI18n();
  const points = usePoints();
  const wallet = useWallet();
  const apply = useApplyRewards();
  const pts = points.data?.balance ?? 0;
  const minPts = points.data?.rules?.minRedeem ?? 500;
  const perRM = points.data?.rules?.redeemPointsPerRM ?? 100;
  const w = wallet.data?.balance ?? 0;
  const canPts = pts >= minPts;
  return (
    <div className="mt-3 space-y-2 rounded-xl bg-stone-50 p-3 text-xs">
      <label className={`flex items-center justify-between gap-2 ${canPts ? "" : "opacity-60"}`}>
        <span className="flex items-center gap-2">
          <input
            type="checkbox"
            className="size-4 accent-brand-600"
            checked={!!cart.usePoints && canPts}
            disabled={!canPts || apply.isPending}
            onChange={(e) => apply.mutate({ usePoints: e.target.checked })}
          />
          {t("Use points")} <span className="text-stone-500">({pts.toLocaleString()} = {formatRM(pts / perRM)})</span>
        </span>
        {!canPts && <span className="text-stone-500">{t("from {n}", { n: minPts })}</span>}
      </label>
      <label className={`flex items-center justify-between gap-2 ${w > 0 ? "" : "opacity-60"}`}>
        <span className="flex items-center gap-2">
          <input
            type="checkbox"
            className="size-4 accent-brand-600"
            checked={!!cart.useWallet && w > 0}
            disabled={w <= 0 || apply.isPending}
            onChange={(e) => apply.mutate({ useWallet: e.target.checked })}
          />
          {t("Use wallet")} <span className="text-stone-500">({formatRM(w)})</span>
        </span>
        {apply.isPending && <Spinner className="size-3" />}
      </label>
      <p className="text-stone-500">
        {t("You'll earn")} <strong className="text-stone-800">{t("{n} points", { n: cart.totals?.pointsToEarn ?? 0 })}</strong> {t("when this order is delivered.")}
      </p>
    </div>
  );
}
