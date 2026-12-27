import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { useAdjustOrder } from "../../api";
import { canAdjust, type AdjustRequestItem, type Outcome } from "../../logic";
import type { AdminOrder } from "../../types";

const SUBSTITUTION: Record<string, string> = { similar: "Replace with similar", call: "Call first", refund: "Refund if unavailable" };
const OUTCOMES: [Outcome, string][] = [["as-ordered", "Packed as ordered"], ["substituted", "Substituted"], ["unavailable", "Unavailable → refund"]];

interface RowState {
  grams: string;
  outcome: Outcome;
  substitute: string;
}

/** The toast after saving (prototype commerce-ext adjustOrder messages). */
export function adjustMessage(t: (k: string, v?: Record<string, string | number>) => string, difference: number): string {
  if (difference < 0) return t("Saved. {rm} refunded.", { rm: formatRM(-difference) });
  if (difference > 0) return t("Saved. {rm} charged from the hold.", { rm: formatRM(difference) });
  return t("Saved. No price change.");
}

/**
 * "Pick, weigh & pack" (prototype admin-ops.js orderDetail): actual grams for weighed items, packing outcome and the
 * substitute per item. Editable until the order leaves the store; lower weight or unavailable items are refunded.
 */
export function AdjustItemsCard({ order, canEdit }: { order: AdminOrder; canEdit: boolean }) {
  const { t } = useI18n();
  const adjust = useAdjustOrder(order.id);
  const open = canAdjust(order.status);
  const editable = canEdit && open;
  const [rows, setRows] = useState<RowState[]>(() =>
    order.items.map((it) => ({ grams: it.actualGrams != null ? String(it.actualGrams) : "", outcome: it.outcome ?? "as-ordered", substitute: it.substituteName ?? "" })),
  );
  const set = (i: number, patch: Partial<RowState>) => setRows((rs) => rs.map((r, j) => (j === i ? { ...r, ...patch } : r)));

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const items: AdjustRequestItem[] = rows.map((r, index) => ({
      index, outcome: r.outcome, substituteName: r.outcome === "substituted" ? r.substitute.trim() || null : null,
      actualGrams: order.items[index].weighed && r.grams.trim() !== "" ? Number(r.grams) : null,
    }));
    adjust.mutate({ items }, {
      onSuccess: (r) => toast.success(adjustMessage(t, r.difference)),
      onError: (err) => toast.error(isApiError(err) && Object.keys(err.fields).length ? Object.values(err.fields)[0] : errorMessage(err)),
    });
  };

  return (
    <form onSubmit={submit} className="card" aria-labelledby="pack-title" noValidate>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 id="pack-title" className="card-title">{t("Pick, weigh & pack")}</h2>
        {!open && <span className="text-xs text-stone-500">{t("Locked after packing")}</span>}
      </div>
      <div className="mt-3 overflow-x-auto">
        <table className="min-w-full text-left">
          <thead className="text-[11px] text-stone-500 uppercase">
            <tr>
              <th className="pr-3 pb-2">{t("Item")}</th>
              <th className="pr-3 pb-2">{t("Price")}</th>
              <th className="pr-3 pb-2">{t("Weight")}</th>
              <th className="pb-2">{t("Outcome")}</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {order.items.map((it, i) => {
              const name = it.name.split("|")[0].trim();
              const options = [it.cut, ...(it.addons ?? [])].filter(Boolean).join(", ");
              return (
                <tr key={`${it.productId}-${i}`} className="align-top">
                  <td className="py-2 pr-3">
                    <div className="flex gap-2">
                      {it.image ? <img src={it.image} alt="" className="size-10 shrink-0 rounded-lg border border-stone-200 object-cover" loading="lazy" /> : <span className="size-10 shrink-0 rounded-lg bg-stone-100" aria-hidden="true" />}
                      <div className="text-xs">
                        <p className="text-sm font-semibold">{name}</p>
                        <p className="text-stone-500">{it.variant}{options ? ` · ${options}` : ""} × {it.qty}</p>
                        <p className="text-stone-500">{t("If unavailable")}: <strong>{it.substitution ? t(SUBSTITUTION[it.substitution] ?? it.substitution) : "—"}</strong></p>
                      </div>
                    </div>
                  </td>
                  <td className="py-2 pr-3 text-xs">
                    {formatRM(it.lineTotal)}
                    {it.finalTotal != null && it.finalTotal !== it.lineTotal && <><br /><span className="font-semibold text-brand-700">→ {formatRM(it.finalTotal)}</span></>}
                  </td>
                  <td className="py-2 pr-3">
                    {it.weighed ? (
                      <label className="block text-[11px] text-stone-500">
                        {t("Actual g")} <span className="text-stone-400">({t("ordered {g}", { g: it.estGrams ?? 0 })})</span>
                        <input type="number" inputMode="numeric" min={0} step={1} className="input h-8 w-28" value={rows[i].grams} disabled={!editable} onChange={(e) => set(i, { grams: e.target.value })} />
                      </label>
                    ) : (
                      <span className="text-[11px] text-stone-400">{t("Fixed size")}</span>
                    )}
                  </td>
                  <td className="py-2">
                    <select className="input h-8 text-xs" value={rows[i].outcome} disabled={!editable} onChange={(e) => set(i, { outcome: e.target.value as Outcome })} aria-label={t("Packing outcome")}>
                      {OUTCOMES.map(([k, l]) => <option key={k} value={k}>{t(l)}</option>)}
                    </select>
                    <input className="input mt-1 h-8 text-xs" value={rows[i].substitute} disabled={!editable} placeholder={t("Substitute item")} aria-label={t("Substitute for {name}", { name })} onChange={(e) => set(i, { substitute: e.target.value })} />
                  </td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
      {editable && (
        <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
          <p className="text-xs text-stone-500">
            {t("Lower weight or unavailable items are refunded automatically; extra weight is taken from the hold (max {rm}).", { rm: formatRM(order.hold ?? order.totals.weightHold ?? 0) })}
          </p>
          <button className="btn btn-primary btn-sm" disabled={adjust.isPending}>{t("Save packing & notify customer")}</button>
        </div>
      )}
    </form>
  );
}
