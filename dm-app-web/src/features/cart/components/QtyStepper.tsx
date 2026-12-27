import { Minus, Plus, Trash2 } from "lucide-react";
import { useI18n } from "@/i18n";

/**
 * − qty + (prototype cart line). In the cart the minus becomes a bin at 1 (removes the line);
 * in the checkout summary (`minOne`) it is disabled at 1.
 */
export function QtyStepper({ qty, max, name, onChange, onRemove, minOne = false, disabled = false }: {
  qty: number;
  max: number;
  name: string;
  onChange: (qty: number) => void;
  onRemove?: () => void;
  minOne?: boolean;
  disabled?: boolean;
}) {
  const { t } = useI18n();
  const removeMode = qty <= 1 && !minOne && !!onRemove;
  return (
    <span className="flex items-center gap-1" role="group" aria-label={t("Quantity for {name}", { name })}>
      <button
        type="button"
        className="flex size-6 items-center justify-center rounded-full ring-1 ring-stone-300 disabled:opacity-40"
        aria-label={removeMode ? t("Remove") : t("Decrease")}
        disabled={disabled || (qty <= 1 && !removeMode)}
        onClick={() => (removeMode ? onRemove?.() : onChange(qty - 1))}
      >
        {removeMode ? <Trash2 className="size-3" /> : <Minus className="size-3" />}
      </button>
      <span className="w-6 text-center text-sm font-semibold" aria-live="polite">{qty}</span>
      <button
        type="button"
        className="flex size-6 items-center justify-center rounded-full ring-1 ring-stone-300 disabled:opacity-40"
        aria-label={t("Increase")}
        disabled={disabled || qty >= max}
        title={qty >= max ? t("You already have the maximum ({n}) of this item.", { n: max }) : undefined}
        onClick={() => onChange(qty + 1)}
      >
        <Plus className="size-3" />
      </button>
    </span>
  );
}
