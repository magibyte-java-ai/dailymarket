import { ChevronDown } from "lucide-react";
import type { Substitution } from "@/api/types";
import { useI18n } from "@/i18n";
import { SUBSTITUTION_OPTIONS } from "../types";

/** "If an item is unavailable" default for every line (each line can override it). */
export function SubstitutionDefault({ value, onChange, disabled }: { value: Substitution; onChange: (s: Substitution) => void; disabled?: boolean }) {
  const { t } = useI18n();
  const current = SUBSTITUTION_OPTIONS.find((o) => o.id === value) ?? SUBSTITUTION_OPTIONS[0];
  return (
    <details className="group mt-3 rounded-xl border border-stone-200 p-3 text-sm">
      <summary className="flex cursor-pointer list-none items-center justify-between gap-2 font-semibold">
        {t("If an item is unavailable")}
        <span className="flex items-center gap-1 text-xs font-normal text-muted-foreground">
          {t(current.short)} <ChevronDown className="size-3.5 transition group-open:rotate-180" />
        </span>
      </summary>
      <fieldset className="mt-2 space-y-1" disabled={disabled}>
        <legend className="sr-only">{t("Default substitution")}</legend>
        {SUBSTITUTION_OPTIONS.map((o) => (
          <label key={o.id} className="flex cursor-pointer items-start gap-2 rounded-lg p-2 hover:bg-stone-50">
            <input type="radio" name="subDefault" value={o.id} checked={value === o.id} onChange={() => onChange(o.id)} className="mt-1 accent-brand-600" />
            <span>
              <span className="block font-semibold">{t(o.label)}</span>
              <span className="block text-xs text-muted-foreground">{t(o.text)}</span>
            </span>
          </label>
        ))}
        <p className="text-[11px] text-muted-foreground">{t("Applies to every item unless you choose differently on the item.")}</p>
      </fieldset>
    </details>
  );
}
