import type { Totals } from "@/api/types";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";

/** "RM12.00 more to Free Delivery!" with a progress bar, or "🎉 Free Delivery on this order!" (prototype freeDeliveryBar). */
export function FreeDeliveryBar({ totals, className }: { totals: Totals | null | undefined; className?: string }) {
  const { t } = useI18n();
  if (!totals?.subtotal) return null;
  const left = totals.amountToFreeShipping ?? 0;
  if (!left) return <p className={cn("flex items-center gap-1 text-[11px] font-semibold text-brand-700", className)}>🎉 {t("Free Delivery on this order!")}</p>;
  const freeOver = totals.freeOver ?? left;
  const pct = Math.max(4, Math.min(100, ((freeOver - left) / freeOver) * 100));
  return (
    <div className={cn("w-40 text-right", className)}>
      <p className="text-[11px] font-semibold text-brand-700">{t("{x} more to Free Delivery!", { x: formatRM(left) })}</p>
      <div className="mt-1 h-1 overflow-hidden rounded-full bg-stone-200" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(pct)} aria-label={t("Progress to free delivery")}>
        <div className="h-full rounded-full bg-brand-600" style={{ width: `${pct}%` }} />
      </div>
    </div>
  );
}
