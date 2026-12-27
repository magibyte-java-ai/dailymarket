import { useState, type FormEvent } from "react";
import { Link, useSearchParams } from "react-router";
import type { OrderStatus } from "@/api/types";
import { useListParams } from "@/components/admin/useListParams";
import { useI18n } from "@/i18n";
import { useAdminOrders, useDashboard } from "../api";
import { AdminKpis } from "../components/AdminKpis";
import { ActingBar } from "../components/ActingBar";
import { AdminTitle, DELIVERY_METHOD_LABEL, useDocumentTitle } from "../components/common";
import { Guard } from "../components/Guard";
import { useMoveOrderAction } from "../components/MoveOrder";
import { OrdersHeading, OrdersTable } from "../components/OrdersTable";
import { StageCounters } from "../components/StageCounters";
import { ORDER_STATUSES, ORDER_STATUS_LABEL } from "../logic";

/** Search and filters kept in the URL (prototype shells.js ORDER_FILTERS; `payment` is the API's name for "pay"). */
const FILTERS = ["q", "payment", "method", "from", "to", "sort"] as const;
const SORTS: [string, string][] = [["lagging", "Needs attention first"], ["newest", "Newest first"], ["oldest", "Oldest first"], ["total-desc", "Highest total"]];

export default function OrdersAdminPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Orders"));
  return (
    <div className="space-y-6">
      <AdminTitle actingBar={false}>{t("Orders")}</AdminTitle>
      <AdminKpis />
      <ActingBar />
      <Guard perm="orders">
        <OrdersBoard />
      </Guard>
    </div>
  );
}

function OrdersBoard() {
  const { t } = useI18n();
  const list = useListParams({ sort: "lagging" });
  const [, setParams] = useSearchParams();
  const raw = list.get("stage");
  const stage = raw === "lagging" || ORDER_STATUSES.includes(raw as OrderStatus) ? raw : "";
  const orders = useAdminOrders({ ...list.query, stage: stage || undefined });
  const dash = useDashboard();
  const { onMove, movingId, dialog } = useMoveOrderAction();

  // clicking a stage keeps the current search / filters
  const keep = new URLSearchParams();
  FILTERS.forEach((k) => list.get(k) && keep.set(k, list.get(k)));
  const q = list.get("q");
  const searched = ["q", "payment", "method", "from", "to"].some((k) => list.get(k));
  const title = q ? t("Results for “{q}”", { q }) : stage === "lagging" ? t("Lagging orders") : stage ? t("{stage} orders", { stage: t(ORDER_STATUS_LABEL[stage as OrderStatus]) }) : t("All orders");

  /** Search applies on Search / Enter; selects and dates apply as soon as they change (prototype data-order-filter). */
  const apply = (patch: Record<string, string>) => {
    setParams((prev) => {
      const next = new URLSearchParams();
      if (stage) next.set("stage", stage);
      FILTERS.forEach((k) => {
        const v = (k in patch ? patch[k] : prev.get(k)) ?? "";
        if (v && !(k === "sort" && v === "lagging")) next.set(k, v);
      });
      return next;
    }, { replace: true });
  };

  return (
    <div className="space-y-6">
      {dash.data && <StageCounters stages={dash.data.stages} base="/admin/orders" active={stage} keep={keep.toString()} />}
      <SearchForm key={q} list={list} stage={stage} onApply={apply} />
      <section aria-labelledby="orders-title" className="space-y-2">
        <OrdersHeading title={title} total={orders.data?.meta.total} />
        <OrdersTable
          rows={orders.data?.items}
          meta={orders.data?.meta}
          loading={orders.isFetching}
          error={orders.error}
          onRetry={() => void orders.refetch()}
          onPageChange={list.setPage}
          onMove={onMove}
          movingId={movingId}
          empty={{ title: q ? t("No orders match “{q}”.", { q }) : t("No {what}.", { what: title.toLowerCase() }), text: searched ? t("Clear the search to see every order.") : undefined }}
        />
      </section>
      {dialog}
    </div>
  );
}

function SearchForm({ list, stage, onApply }: { list: ReturnType<typeof useListParams>; stage: string; onApply: (patch: Record<string, string>) => void }) {
  const { t } = useI18n();
  const [q, setQ] = useState(list.get("q"));
  const active = ["q", "payment", "method", "from", "to"].some((k) => list.get(k)) || (list.get("sort") !== "" && list.get("sort") !== "lagging");
  const submit = (e: FormEvent) => {
    e.preventDefault();
    onApply({ q: q.trim() });
  };
  const select = (name: string, label: string, options: [string, string][]) => (
    <label className="field">
      <span className="field-label">{label}</span>
      <select className="input" value={list.get(name)} onChange={(e) => onApply({ [name]: e.target.value })}>
        {options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
      </select>
    </label>
  );
  return (
    <form role="search" onSubmit={submit} className="card space-y-3 p-4">
      <div className="form-row sm:grid-cols-[2fr_1fr_1fr]">
        <label className="field">
          <span className="field-label">{t("Search orders")}</span>
          <input className="input" value={q} onChange={(e) => setQ(e.target.value)} placeholder={t("Order no., customer name, e-mail, phone, product, tracking no.")} />
        </label>
        {select("payment", t("Payment"), [["", t("Any payment")], ["paid", t("Paid")], ["unpaid", t("Unpaid")], ["cod", t("Cash on delivery")], ["refunded", t("Has a refund")]])}
        {select("method", t("Delivery option"), [["", t("Any delivery")], ...Object.entries(DELIVERY_METHOD_LABEL).map(([k, l]): [string, string] => [k, t(l)])])}
      </div>
      <div className="form-row sm:grid-cols-[1fr_1fr_1fr_auto]">
        <label className="field">
          <span className="field-label">{t("Ordered from")}</span>
          <input type="date" className="input" value={list.get("from")} onChange={(e) => onApply({ from: e.target.value })} />
        </label>
        <label className="field">
          <span className="field-label">{t("Ordered to")}</span>
          <input type="date" className="input" value={list.get("to")} onChange={(e) => onApply({ to: e.target.value })} />
        </label>
        <label className="field">
          <span className="field-label">{t("Sort by")}</span>
          <select className="input" value={list.get("sort") || "lagging"} onChange={(e) => onApply({ sort: e.target.value })}>
            {SORTS.map(([v, l]) => <option key={v} value={v}>{t(l)}</option>)}
          </select>
        </label>
        <div className="field">
          <span className="field-label">&nbsp;</span>
          <div className="flex gap-2">
            {active && <Link to={`/admin/orders${stage ? `?stage=${stage}` : ""}`} className="btn btn-ghost">{t("Clear")}</Link>}
            <button className="btn btn-primary">{t("Search")}</button>
          </div>
        </div>
      </div>
    </form>
  );
}
