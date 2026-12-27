import { Link } from "react-router";
import type { OrderStatus } from "@/api/types";
import { useI18n } from "@/i18n";
import { formatDate, formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import type { OrderListItem } from "../types";
import { customerStatusOf, FLOW, stepLabel } from "../status";
import { OrderStatusChip } from "./parts";

/** One order in My Orders (prototype account.js ordersSection). */
export function OrderCard({ order }: { order: OrderListItem }) {
  const { t, lang } = useI18n();
  const status = order.customerStatus ?? customerStatusOf({ status: order.status, payment: { status: order.paymentStatus ?? "paid", method: "" } });
  const finished = order.status === "delivered" || order.status === "canceled";
  return (
    <li>
      <Link
        to={`/account/orders/${encodeURIComponent(order.id)}`}
        className="flex w-full items-start justify-between gap-3 rounded-xl bg-white p-4 text-left text-xs leading-relaxed shadow-sm ring-1 ring-stone-100 hover:ring-brand-200"
      >
        <span className="min-w-0">
          <span className="block text-sm font-semibold">{t("Order No. #{id}", { id: order.id.replace("DM-", "") })}</span>
          {order.deliveredAt && <span className="block">{t("Delivered on {date}", { date: formatDate(order.deliveredAt, lang) })}</span>}
          <span className="block">{t("Ordered items ({n})", { n: order.itemCount })}</span>
          <span className="block">{t("Ordered on {date}", { date: formatDate(order.createdAt, lang) })}</span>
          <span className="block font-semibold">{t("Total {amount}", { amount: formatRM(order.total) })}</span>
          <span className="mt-2 block">
            <MiniProgress status={order.status} pickup={order.fulfilment?.type === "pickup"} />
          </span>
        </span>
        <span className="flex shrink-0 flex-col items-end gap-2">
          <OrderStatusChip status={status} />
          <span className="text-xs font-semibold text-brand-700">{finished ? t("View details") : t("Track order")} ›</span>
        </span>
      </Link>
    </li>
  );
}

/** Small progress bar for order lists (prototype tracking.js mini). */
export function MiniProgress({ status, pickup }: { status: OrderStatus; pickup: boolean }) {
  const { t } = useI18n();
  if (status === "canceled") return <span className="text-[11px] text-rose-600">{t("Canceled")}</span>;
  const reached = FLOW.indexOf(status);
  const current = FLOW[Math.max(0, reached)];
  return (
    <span className="flex items-center gap-2">
      <span className="flex gap-0.5" aria-hidden="true">
        {FLOW.map((s, i) => <span key={s} className={cn("h-1.5 w-5 rounded-full", i <= reached ? "bg-brand-600" : "bg-stone-200")} />)}
      </span>
      <span className="text-[11px] text-stone-600">{t(stepLabel(current, pickup))} · {reached + 1}/5</span>
    </span>
  );
}
