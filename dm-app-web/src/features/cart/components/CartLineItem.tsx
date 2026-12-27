import { Link } from "react-router";
import { Check, Pencil } from "lucide-react";
import type { CartLine, Substitution } from "@/api/types";
import { ProductImage } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { editHref, shortName, SUBSTITUTION_OPTIONS } from "../types";
import { QtyStepper } from "./QtyStepper";

/** Chosen options as labelled tags: "Cutting Type: Fillet +RM6.00", "Sauces: Chilli Sauce" (prototype optionTags). */
export function OptionTags({ line }: { line: Pick<CartLine, "cut" | "addons" | "options"> }) {
  const { t } = useI18n();
  const picked = line.options ?? [line.cut, ...(line.addons ?? [])].filter((x): x is string => !!x).map((label) => ({ label, group: null, price: 0 }));
  if (!picked.length) return null;
  return (
    <ul className="mt-1 flex flex-wrap gap-1" aria-label={t("Chosen options")}>
      {picked.map((o) => (
        <li key={o.label} className="rounded-md bg-stone-100 px-1.5 py-0.5 text-[10px] leading-tight text-stone-700">
          {o.group && <span className="text-stone-500">{o.group}:</span>} <span className="font-semibold">{o.label}</span>
          {o.price ? <span className="text-stone-500"> +{formatRM(o.price)}</span> : null}
        </li>
      ))}
    </ul>
  );
}

/** One cart line (prototype views/commerce.js line()): tick, photo, name + Edit, size · price, options, "If unavailable", total, − qty +. */
export function CartLineItem({ line, onQty, onRemove, onToggle, onSubstitution, busy }: {
  line: CartLine;
  onQty: (qty: number) => void;
  onRemove: () => void;
  onToggle: (selected: boolean) => void;
  onSubstitution: (s: Substitution) => void;
  busy?: boolean;
}) {
  const { t } = useI18n();
  const name = shortName(line.product.name);
  const max = Math.max(1, line.product.maxQty ?? 10);
  const productHref = `/product/${encodeURIComponent(line.productId)}`;
  return (
    <li className="flex items-start gap-3 py-3">
      <button
        type="button"
        role="checkbox"
        aria-checked={line.selected}
        aria-label={t("Include {name} in checkout", { name: line.product.name })}
        onClick={() => onToggle(!line.selected)}
        className={cn("mt-5 flex size-5 shrink-0 items-center justify-center rounded-full", line.selected ? "bg-brand-600 text-white" : "ring-1 ring-stone-300")}
      >
        {line.selected && <Check className="size-3" />}
      </button>
      <Link to={productHref} tabIndex={-1} aria-hidden="true" className="shrink-0">
        <ProductImage src={line.product.image} emoji={line.product.emoji} alt="" className="h-14 w-16 rounded-lg border border-stone-100 bg-white p-1 text-3xl" />
      </Link>
      <div className="min-w-0 flex-1">
        <div className="flex items-start justify-between gap-2">
          <Link to={productHref} className="truncate text-sm font-semibold hover:text-brand-700">{name}</Link>
          {line.product.canEdit && (
            <Link to={editHref(line, "cart")} className="shrink-0 text-[11px] font-semibold text-brand-700 hover:underline" aria-label={t("Edit {name} options", { name })}>
              <Pencil className="inline size-3" /> {t("Edit")}
            </Link>
          )}
        </div>
        <p className="text-[11px] text-stone-500">
          {line.product.variantLabel} · {formatRM(line.unitPrice - line.optionsExtra)}
          {line.optionsExtra > 0 && <span className="text-stone-400"> + {t("options")} {formatRM(line.optionsExtra)}</span>}
        </p>
        <OptionTags line={line} />
        <label className="mt-1 flex items-center gap-1.5 text-[11px] text-stone-600">
          <span className="shrink-0">{t("If unavailable:")}</span>
          <select
            className="h-7 rounded-md border border-stone-200 bg-white px-1 text-[11px]"
            value={line.substitution ?? "similar"}
            onChange={(e) => onSubstitution(e.target.value as Substitution)}
            aria-label={t("If {name} is unavailable", { name })}
          >
            {SUBSTITUTION_OPTIONS.map((o) => (
              <option key={o.id} value={o.id}>{t(o.short)}</option>
            ))}
          </select>
        </label>
        <div className="mt-1 flex items-center justify-between">
          <span className="text-sm font-bold">{formatRM(line.lineTotal)}</span>
          <QtyStepper qty={line.qty} max={max} name={line.product.name} onChange={onQty} onRemove={onRemove} disabled={busy} />
        </div>
      </div>
    </li>
  );
}
