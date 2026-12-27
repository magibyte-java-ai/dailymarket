import { Link, useParams } from "react-router";
import { Package } from "lucide-react";
import { isApiError } from "@/api/errors";
import { useAuth } from "@/auth/AuthProvider";
import { EmptyState, ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatDateTime, formatRM } from "@/lib/format";
import { useAdminOrder } from "../api";
import { AdminTitle, BackLink, useDocumentTitle } from "../components/common";
import { Guard } from "../components/Guard";
import { useMoveOrderAction } from "../components/MoveOrder";
import { AdjustItemsCard } from "../components/order/AdjustItemsCard";
import { CustomerCard, DriverCard, HistoryCard, NotesCard, PaymentCard, RefundCard } from "../components/order/OrderCards";
import { ORDER_STATUS_LABEL, nextStatuses, refundedAmount } from "../logic";
import type { AdminOrder } from "../types";

/** "Order details" (prototype admin-ops.js orderDetail, #/admin/orders?id=…). */
export default function OrderAdminDetailPage() {
  const { orderId = "" } = useParams();
  const { t } = useI18n();
  useDocumentTitle(orderId);
  return (
    <div className="space-y-6">
      <AdminTitle>{t("Order details")}</AdminTitle>
      <Guard perm="orders">
        <OrderDetail id={orderId} />
      </Guard>
    </div>
  );
}

function OrderDetail({ id }: { id: string }) {
  const { t } = useI18n();
  const q = useAdminOrder(id);
  if (q.isLoading) return <LoadingBlock />;
  if (q.error && isApiError(q.error) && q.error.status === 404) {
    return <EmptyState icon="🔎" title={t("Order not found")} action={<Link to="/admin/orders" className="btn btn-primary">{t("All orders")}</Link>} />;
  }
  if (q.error || !q.data) return <div className="card"><ErrorState error={q.error} onRetry={() => void q.refetch()} /></div>;
  return <OrderView o={q.data} />;
}

function OrderView({ o }: { o: AdminOrder }) {
  const { t, lang } = useI18n();
  const { can } = useAuth();
  const canEdit = can("orders");
  const { onMove, movingId, dialog } = useMoveOrderAction();
  const next = nextStatuses(o.status);
  const refunded = refundedAmount(o);
  // re-mount the packing form whenever the server's packing state changes
  const packKey = `${o.status}|${o.finalTotal ?? ""}|${o.adjustments?.length ?? 0}`;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <BackLink to="/admin/orders">{t("All orders")}</BackLink>
        <div className="no-print flex flex-wrap gap-2">
          <button type="button" className="btn btn-outline btn-sm" onClick={() => window.print()}><Package className="size-3.5" /> {t("Print packing slip")}</button>
          {canEdit && next.length > 0 && (
            <select className="input h-8 w-auto text-xs" value="" disabled={movingId === o.id} aria-label={t("Move order")} onChange={(e) => e.target.value && onMove(o.id, e.target.value as (typeof next)[number])}>
              <option value="">{t("Move to…")}</option>
              {next.map((s) => <option key={s} value={s}>{t(ORDER_STATUS_LABEL[s])}</option>)}
            </select>
          )}
        </div>
      </div>
      <div className="grid gap-4 lg:grid-cols-[1fr_20rem]">
        <div className="min-w-0 space-y-4">
          <section className="card">
            <div className="flex flex-wrap items-start justify-between gap-2">
              <div>
                <p className="text-xs text-stone-500 uppercase">{t("Order")}</p>
                <h2 className="text-xl font-bold">{o.id}</h2>
                <p className="text-xs text-stone-500">
                  {formatDateTime(o.createdAt, lang)} · {t(ORDER_STATUS_LABEL[o.status])}{o.status === "in_transit" && o.tracking ? ` · ${o.tracking.number}` : ""}
                </p>
              </div>
              <div className="text-right text-sm">
                <p>{t("Total")} <strong>{formatRM(o.totals.total)}</strong></p>
                {o.finalTotal != null && <p>{t("Final")} <strong className="text-brand-700">{formatRM(o.finalTotal)}</strong></p>}
                {refunded > 0 && <p className="text-rose-600">{t("Refunded {rm}", { rm: formatRM(refunded) })}</p>}
                {o.hold ? <p className="text-xs text-stone-500">{t("Hold {rm}", { rm: formatRM(o.hold) })}</p> : null}
              </div>
            </div>
          </section>
          <AdjustItemsCard key={packKey} order={o} canEdit={canEdit} />
          <RefundCard order={o} canEdit={canEdit} />
          <NotesCard order={o} canEdit={canEdit} />
        </div>
        <aside className="space-y-4 print:hidden">
          <CustomerCard order={o} />
          <PaymentCard order={o} canEdit={canEdit} />
          {o.fulfilment.type !== "pickup" && <DriverCard key={o.tracking?.driver?.name ?? ""} order={o} canEdit={canEdit} />}
          <HistoryCard order={o} />
        </aside>
      </div>
      {dialog}
    </div>
  );
}
