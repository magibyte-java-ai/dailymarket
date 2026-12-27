import { Link } from "react-router";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { LAGGING_HOURS, ORDER_STATUS_LABEL } from "../logic";
import type { StageCount } from "../types";
import { STAGE_STYLE } from "./common";

/**
 * "Order stages": one tile per stage with a lagging badge when orders sit too long (prototype shells.js stageCounters).
 * Tiles link to `base?stage=…`; on the orders page `keep` carries the current search and filters along.
 */
export function StageCounters({ stages, base, active, keep = "" }: { stages: StageCount[]; base: string; active?: string; keep?: string }) {
  const { t } = useI18n();
  const totalLagging = stages.reduce((n, s) => n + s.lagging, 0);
  const extra = keep ? `&${keep}` : "";

  return (
    <section aria-labelledby="stage-title" className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h2 id="stage-title" className="text-lg font-bold">{t("Order stages")}</h2>
        <div className="flex gap-2 text-sm">
          <Link
            to={`${base}?stage=lagging`}
            className={cn("rounded-full px-3 py-1 font-semibold", totalLagging ? "bg-rose-600 text-white" : "bg-stone-200 text-stone-700", active === "lagging" && "ring-2 ring-stone-900 ring-offset-1")}
          >
            ⚠ {t("{n} lagging", { n: totalLagging })}
          </Link>
          {active && <Link to={base} className="rounded-full border border-stone-300 px-3 py-1">{t("Clear filter")}</Link>}
        </div>
      </div>
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-6">
        {stages.map((s) => {
          const st = STAGE_STYLE[s.id];
          const limit = LAGGING_HOURS[s.id];
          const on = active === s.id;
          return (
            <Link key={s.id} to={`${base}?stage=${s.id}${extra}`} aria-current={on} className={cn("block rounded-2xl border p-4 transition hover:shadow-md", st.tone, on && "ring-2 ring-stone-900 ring-offset-1")}>
              <p className="flex items-center justify-between text-sm font-semibold"><span>{t(ORDER_STATUS_LABEL[s.id])}</span><span aria-hidden="true">{st.icon}</span></p>
              <p className="mt-1 text-3xl font-bold text-stone-900">{s.count}</p>
              <p className="mt-1 text-xs">
                {limit == null ? (
                  t("Final stage")
                ) : s.lagging ? (
                  <>
                    <span className="rounded-full bg-rose-600 px-2 py-0.5 font-semibold text-white">{t("{n} lagging", { n: s.lagging })}</span>{" "}
                    <span className="opacity-80">&gt; {limit} h</span>
                  </>
                ) : (
                  t("On track · flag after {h} h", { h: limit })
                )}
              </p>
            </Link>
          );
        })}
      </div>
    </section>
  );
}
