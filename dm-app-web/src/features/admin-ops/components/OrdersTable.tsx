import type { ReactNode } from "react";
import { Link } from "react-router";
import type { OrderStatus, PageMeta } from "@/api/types";
import { DataTable, type Column } from "@/components/admin/DataTable";
import { useI18n } from "@/i18n";
import { formatDate, formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { ORDER_STATUS_LABEL, ageText, nextStatuses } from "../logic";
import type { AdminOrderRow } from "../types";
import { StageLabel } from "./common";

interface Props {
  rows: AdminOrderRow[] | undefined;
  meta?: PageMeta;
  loading?: boolean;
  error?: unknown;
  onRetry?: () => void;
  onPageChange?: (page: number) => void;
  /** "Move to…" per row; without it the column shows nothing (no orders permission) */
  onMove?: (id: string, status: OrderStatus) => void;
  movingId?: string | null;
  empty?: { title: string; text?: string };
}

/**
 * The prototype's orders table (shells.js ordersTable), shared by the Dashboard and Orders pages:
 * Order · Customer · Total · Stage · In stage · Action. Lagging rows are highlighted.
 */
export function OrdersTable(p: Props) {
  const { t, lang } = useI18n();
  const columns: Column<AdminOrderRow>[] = [
    {
      key: "id", header: t("Order"),
      cell: (o) => <Link to={`/admin/orders/${encodeURIComponent(o.id)}`} className="font-semibold text-brand-700 hover:underline">{o.id}</Link>,
    },
    {
      key: "customer", header: t("Customer"),
      cell: (o) => (
        <div className="min-w-32">
          {o.customer || t("Guest")}
          {o.zoneId && (
            <span className="block text-xs text-stone-500">
              {t("Zone {z}", { z: o.zoneId })}{o.deliveryDate ? ` · ${formatDate(o.deliveryDate, lang)}` : ""}{o.slot ? `, ${o.slot}` : ""}
            </span>
          )}
        </div>
      ),
    },
    { key: "total", header: t("Total"), cell: (o) => formatRM(o.total) },
    { key: "status", header: t("Stage"), cell: (o) => <StageLabel status={o.status} /> },
    {
      key: "age", header: t("In stage"),
      cell: (o) => (
        <span className={cn("whitespace-nowrap", o.lagging ? "font-semibold text-rose-700" : "text-stone-600")}>
          {ageText(o.hoursInStage)}
          {o.lagging && <span aria-label={t("Lagging")}> ⚠</span>}
        </span>
      ),
    },
    {
      key: "action", header: t("Action"),
      cell: (o) => {
        const next = nextStatuses(o.status);
        if (!next.length) return <span className="text-xs text-stone-500">{t("Closed")}</span>;
        if (!p.onMove) return null;
        return (
          <select
            className="input"
            value=""
            disabled={p.movingId === o.id}
            aria-label={t("Move {id} to", { id: o.id })}
            onChange={(e) => e.target.value && p.onMove!(o.id, e.target.value as OrderStatus)}
          >
            <option value="">{t("Move to…")}</option>
            {next.map((s) => <option key={s} value={s}>{t(ORDER_STATUS_LABEL[s])}</option>)}
          </select>
        );
      },
    },
  ];

  return (
    <DataTable
      columns={columns}
      rows={p.rows}
      rowKey={(o) => o.id}
      meta={p.meta}
      loading={p.loading}
      error={p.error}
      onRetry={p.onRetry}
      onPageChange={p.onPageChange}
      rowClassName={(o) => o.lagging && "bg-rose-50"}
      empty={p.empty ?? { title: t("No orders here") }}
    />
  );
}

/** The table's heading row: "All orders (16)" with an optional "View all" link (prototype orders-title). */
export function OrdersHeading({ title, total, action }: { title: string; total?: number; action?: ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-2">
      <h2 id="orders-title" className="font-bold">
        {title} {total != null && <span className="font-normal text-stone-500">({total})</span>}
      </h2>
      {action}
    </div>
  );
}
