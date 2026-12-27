import type { Totals } from "@/api/types";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";

/**
 * Checkout order summary totals (prototype views/checkout.js summary()):
 * Total Items, Subtotal, delivery method, Discount, promotions, SST, points, wallet, Total, weight hold.
 */
export function TotalsList({ totals, methodLabel, className }: { totals: Totals; methodLabel: string; className?: string }) {
  const { t } = useI18n();
  const row = "flex justify-between";
  return (
    <dl className={cn("space-y-1.5 text-sm", className)}>
      <div className={row}><dt>{t("Total Items")}</dt><dd>{totals.itemCount}</dd></div>
      <div className={row}><dt>{t("Subtotal")}</dt><dd>{formatRM(totals.subtotal)}</dd></div>
      <div className={row}>
        <dt>{methodLabel}</dt>
        <dd>
          {totals.shippingSaved ? (
            <><span className="mr-1 text-stone-400 line-through">{formatRM(totals.shippingSaved)}</span>{t("Free")}</>
          ) : !totals.shipping ? (
            t("Free")
          ) : (
            formatRM(totals.shipping)
          )}
        </dd>
      </div>
      {totals.discount > 0 && <div className={row}><dt>{t("Discount")}</dt><dd>− {formatRM(totals.discount)}</dd></div>}
      {totals.promotions.map((p) => (
        <div key={p.id} className={cn(row, "text-brand-700")}><dt>🔥 {p.name}</dt><dd>− {formatRM(p.amount)}</dd></div>
      ))}
      {totals.sst > 0 && (
        <div className={row}>
          <dt>SST {Math.round((totals.taxRate ?? 0.05) * 100)}% <span className="text-[11px] text-stone-500">({t("taxable items")})</span></dt>
          <dd>{formatRM(totals.sst)}</dd>
        </div>
      )}
      {totals.pointsAmount > 0 && <div className={cn(row, "text-brand-700")}><dt>{t("Points")} ({totals.pointsUsed})</dt><dd>− {formatRM(totals.pointsAmount)}</dd></div>}
      {totals.walletAmount > 0 && <div className={cn(row, "text-brand-700")}><dt>{t("Wallet credit")}</dt><dd>− {formatRM(totals.walletAmount)}</dd></div>}
      <div className={cn(row, "border-t border-stone-100 pt-2 font-bold")}>
        <dt>{t("Total")}</dt>
        <dd data-testid="order-total">{formatRM(totals.total)}</dd>
      </div>
      {(totals.weightHold ?? 0) > 0 && (
        <div className={cn(row, "text-[11px] text-stone-500")}>
          <dt>{t("Estimated: items sold by weight (±10%)")}</dt>
          <dd>{t("hold ≤ {x}", { x: formatRM(totals.weightHold ?? 0) })}</dd>
        </div>
      )}
    </dl>
  );
}

/** ⚖️ note for carts with items sold by weight (cart page). */
export function WeightHoldNote({ totals, className }: { totals: Totals; className?: string }) {
  const { t } = useI18n();
  if (!totals.weightHold) return null;
  return (
    <p className={cn("rounded-lg bg-sky-50 px-2 py-1.5 text-[11px] text-sky-900", className)}>
      ⚖️ {t("Some items are sold by weight. Final price may change by up to ±10%; you only pay for the actual weight.")}
    </p>
  );
}

/** Small payment logos row (prototype PAYMENT_LOGOS). */
export function PaymentLogos({ className }: { className?: string }) {
  return (
    <div className={cn("flex flex-wrap items-center justify-center gap-2 text-[10px] font-bold", className)} aria-label="Visa, Mastercard, FPX, GrabPay, Touch 'n Go">
      <span className="rounded bg-white px-1.5 py-0.5 italic text-blue-800 ring-1 ring-stone-200">VISA</span>
      <span className="flex items-center rounded bg-white px-1.5 py-0.5 ring-1 ring-stone-200" aria-hidden="true">
        <span className="size-3 rounded-full bg-red-500" />
        <span className="-ml-1.5 size-3 rounded-full bg-amber-400/90" />
      </span>
      <span className="rounded bg-white px-1.5 py-0.5 text-blue-900 ring-1 ring-stone-200">FPX</span>
      <span className="rounded bg-white px-1.5 py-0.5 text-emerald-600 ring-1 ring-stone-200">Grab<span className="text-emerald-800">Pay</span></span>
      <span className="rounded bg-blue-700 px-1.5 py-0.5 text-white">TnG</span>
    </div>
  );
}
