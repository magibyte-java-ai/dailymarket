import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useDashboard } from "../api";

/**
 * The admin shell's figures on the Dashboard and Orders pages (prototype shells.js SHELLS.admin.kpis):
 * Orders today · Revenue (7 days) · Low / out of stock · Open problem reports · Active coupons.
 */
export function AdminKpis() {
  const { t } = useI18n();
  const d = useDashboard().data;
  const tiles: [string, string][] = [
    [t("Orders today"), d ? String(d.ordersToday) : "—"],
    [t("Revenue (7 days)"), d ? formatRM(d.revenue7d) : "—"],
    [t("Low / out of stock"), d?.lowStock != null ? String(d.lowStock) : "—"],
    [t("Open problem reports"), d?.openClaims != null ? String(d.openClaims) : "—"],
    [t("Active coupons"), d?.activeCoupons != null ? String(d.activeCoupons) : "—"],
  ];
  return (
    <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
      {tiles.map(([label, value]) => (
        <div key={label} className="rounded-2xl border border-stone-200 bg-white p-5">
          <p className="text-sm text-stone-600">{label}</p>
          <p className={cn("mt-1 text-2xl font-bold", value === "—" ? "text-stone-400" : "text-stone-900")}>{value}</p>
        </div>
      ))}
    </div>
  );
}
