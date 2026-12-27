import { Link, useSearchParams } from "react-router";
import type { OrderStatus } from "@/api/types";
import { ErrorState } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { useAdminOrders, useDashboard } from "../api";
import { AdminKpis } from "../components/AdminKpis";
import { ActingBar } from "../components/ActingBar";
import { AdminTitle, useDocumentTitle } from "../components/common";
import { Guard } from "../components/Guard";
import { useMoveOrderAction } from "../components/MoveOrder";
import { OrdersHeading, OrdersTable } from "../components/OrdersTable";
import { StageCounters } from "../components/StageCounters";
import { ORDER_STATUSES, ORDER_STATUS_LABEL } from "../logic";

const LIMIT = 8;

/**
 * Admin home (prototype shells.js: the "" admin page): shell figures, order stages and the 8 orders that need
 * attention most. A stage tile filters this table; "View all" opens Admin › Orders with the same stage.
 */
export default function DashboardPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Dashboard"));
  return (
    <div className="space-y-6">
      <AdminTitle actingBar={false}>{t("Dashboard")}</AdminTitle>
      <AdminKpis />
      <ActingBar />
      <Guard perm="orders">
        <DashboardOrders />
      </Guard>
    </div>
  );
}

function DashboardOrders() {
  const { t } = useI18n();
  const [params] = useSearchParams();
  const raw = params.get("stage") ?? "";
  const stage = raw === "lagging" || ORDER_STATUSES.includes(raw as OrderStatus) ? raw : "";
  const dash = useDashboard();
  const orders = useAdminOrders({ stage: stage || undefined, sort: "lagging", page: 1, pageSize: LIMIT });
  const { onMove, movingId, dialog } = useMoveOrderAction();
  const total = orders.data?.meta.total;
  const title = stage === "lagging" ? t("Lagging orders") : stage ? t("{stage} orders", { stage: t(ORDER_STATUS_LABEL[stage as OrderStatus]) }) : t("All orders");

  return (
    <div className="space-y-6">
      {dash.data ? <StageCounters stages={dash.data.stages} base="/admin" active={stage} /> : dash.error ? <div className="card"><ErrorState error={dash.error} onRetry={() => void dash.refetch()} /></div> : null}
      <section aria-labelledby="orders-title" className="space-y-2">
        <OrdersHeading
          title={title}
          total={total}
          action={total != null && total > LIMIT ? <Link to={`/admin/orders${stage ? `?stage=${stage}` : ""}`} className="text-sm font-semibold text-brand-700 hover:underline">{t("View all")}</Link> : null}
        />
        <OrdersTable
          rows={orders.data?.items}
          loading={orders.isLoading}
          error={orders.error}
          onRetry={() => void orders.refetch()}
          onMove={onMove}
          movingId={movingId}
          empty={{ title: t("No {what}.", { what: title.toLowerCase() }) }}
        />
      </section>
      {dialog}
    </div>
  );
}
