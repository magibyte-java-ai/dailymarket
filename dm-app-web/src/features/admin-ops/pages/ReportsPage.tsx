import { Link, useSearchParams } from "react-router";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useExportReport, useSalesReport } from "../api";
import { AdminTitle, SectionCard, useDocumentTitle } from "../components/common";
import { Guard } from "../components/Guard";
import type { DayRow, ReportType } from "../types";

const PERIODS = [7, 30, 90];

/** "Reports" (prototype admin-ops.js reports): last 7 / 30 / 90 days, CSV exports, figures, revenue bars, top products and coupons. */
export default function ReportsPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Reports"));
  return (
    <div className="space-y-6">
      <AdminTitle>{t("Reports")}</AdminTitle>
      <Guard perm="reports">
        <Reports />
      </Guard>
    </div>
  );
}

function Reports() {
  const { t } = useI18n();
  const [params] = useSearchParams();
  const days = Number(params.get("days")) || 30;
  const report = useSalesReport(days);
  const exp = useExportReport();
  const r = report.data;
  const download = (type: ReportType) => exp.mutate({ type, days });

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex gap-2">
          {PERIODS.map((d) => (
            <Link key={d} to={`/admin/reports?days=${d}`} aria-current={days === d ? "page" : undefined}
              className={cn("rounded-full border px-3 py-1 text-xs font-semibold", days === d ? "border-brand-600 bg-brand-50 text-brand-700" : "border-stone-300")}>
              {t("Last {n} days", { n: d })}
            </Link>
          ))}
        </div>
        <div className="flex gap-2">
          <button type="button" className="btn btn-outline btn-sm" disabled={exp.isPending} onClick={() => download("orders")}>⬇ {t("Orders CSV")}</button>
          <button type="button" className="btn btn-outline btn-sm" disabled={exp.isPending} onClick={() => download("products")}>⬇ {t("Product sales CSV")}</button>
        </div>
      </div>

      {report.isLoading ? <LoadingBlock /> : report.error || !r ? (
        <div className="card"><ErrorState error={report.error} onRetry={() => void report.refetch()} /></div>
      ) : (
        <>
          <div className="grid grid-cols-2 gap-3 lg:grid-cols-5">
            {([[t("Revenue"), formatRM(r.revenue)], [t("Orders"), r.orders], [t("Avg order value"), formatRM(r.orders ? r.revenue / r.orders : 0)], [t("Refunds"), formatRM(r.refunds)], [t("SST collected"), formatRM(r.sst)]] as const).map(([l, v]) => (
              <div key={l} className="card p-4">
                <p className="text-xs text-stone-500">{l}</p>
                <p className="mt-1 text-2xl font-bold">{v}</p>
              </div>
            ))}
          </div>
          <section className="card">
            <h2 className="card-title">{t("Revenue by day")}</h2>
            <RevenueBars days={r.byDay.slice(-Math.min(days, 14))} />
          </section>
          <div className="grid gap-4 lg:grid-cols-2">
            <SectionCard title={t("Top products")}>
              <ol className="space-y-1 text-sm">
                {r.topProducts.length ? r.topProducts.slice(0, 8).map((p, i) => (
                  <li key={p.productId} className="flex justify-between gap-2">
                    <span>{i + 1}. {p.name} <span className="text-xs text-stone-500">× {p.qty}</span></span>
                    <strong>{formatRM(p.sales)}</strong>
                  </li>
                )) : <li className="text-stone-500">{t("No sales in this period.")}</li>}
              </ol>
            </SectionCard>
            <SectionCard title={t("Coupons used")}>
              {r.coupons.length ? (
                <ul className="space-y-1 text-sm">{r.coupons.map((c) => <li key={c.code} className="flex justify-between"><span className="font-mono">{c.code}</span><strong>{c.uses}</strong></li>)}</ul>
              ) : <p className="text-sm text-stone-500">{t("No coupons used in this period.")}</p>}
            </SectionCard>
          </div>
        </>
      )}
    </div>
  );
}

/** Simple bars, one per day (up to the last 14 days of the period), like the prototype. */
function RevenueBars({ days }: { days: DayRow[] }) {
  const { t } = useI18n();
  const max = Math.max(1, ...days.map((d) => d.revenue));
  return (
    <div className="mt-4 flex h-40 items-end gap-1" role="img" aria-label={t("Revenue by day")}>
      {days.map((d) => (
        <div key={d.date} className="flex flex-1 flex-col items-center gap-1" title={`${d.date}: ${formatRM(d.revenue)}`}>
          <div className="w-full rounded-t bg-brand-600" style={{ height: `${Math.max(2, (d.revenue / max) * 140)}px` }} />
          <span className="text-[9px] text-stone-500">{d.date.slice(8)}</span>
        </div>
      ))}
    </div>
  );
}
