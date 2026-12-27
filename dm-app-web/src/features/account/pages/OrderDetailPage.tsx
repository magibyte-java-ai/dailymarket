import type { ReactNode } from "react";
import { Link, useParams } from "react-router";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import type { Order, OrderItem } from "@/api/types";
import { EmptyState, ErrorState, LoadingBlock, ProductImage, Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatDate, formatRM } from "@/lib/format";
import { useClaims, useOrder, useOrderAgainItem, useReorder } from "../api";
import { methodLabel, OrderTrackingPanel } from "../components/OrderTrackingPanel";
import { AccountHeader, addressText, BackLink, OrderStatusChip } from "../components/parts";
import { useDocumentTitle } from "../hooks";
import { canReportProblem, customerStatusOf, deliveredAt, paymentMethodText } from "../status";

const SUB_SHORT: Record<string, string> = { similar: "Replace with similar", call: "Call me first", refund: "Refund if unavailable" };

/**
 * /account/orders/:orderId (prototype account.js): "← All orders", the tracking panel, payment / refunds / rewards,
 * then the items and totals with Order Again and Pay now.
 */
export default function OrderDetailPage() {
  const { orderId = "" } = useParams();
  const { t } = useI18n();
  useDocumentTitle(t("Order details"));
  const { data: order, isPending, isError, error, refetch } = useOrder(orderId);

  let body: ReactNode;
  if (isPending) body = <LoadingBlock />;
  else if (isError)
    body =
      isApiError(error) && error.status === 404 ? (
        <EmptyState icon="🧾" title={t("Order not found")} text={t("It may belong to another account.")} action={<Link to="/account/orders" className="btn btn-primary">{t("My Orders")}</Link>} />
      ) : (
        <ErrorState error={error} onRetry={() => void refetch()} />
      );
  else
    body = (
      <>
        <BackLink to="/account/orders">{t("All orders")}</BackLink>
        <div className="space-y-4">
          <OrderTrackingPanel order={order} />
          <OrderExtras order={order} />
          <div className="card">
            <h2 className="card-title mb-3">{t("Items & payment")}</h2>
            <ItemsAndPayment order={order} />
          </div>
        </div>
      </>
    );

  return (
    <>
      <AccountHeader title="Order details" back={{ to: "/account/orders" }} />
      {body}
    </>
  );
}

/** Payment, refunds & rewards (prototype customer-ext.js orderExtras). */
function OrderExtras({ order: o }: { order: Order }) {
  const { t, lang } = useI18n();
  const { data: claims } = useClaims();
  const tt = o.totals;
  const unpaid = ["unpaid", "pending", "failed"].includes(o.payment.status);
  const payState = unpaid ? t(" · unpaid") : o.payment.status === "cod_due" ? t(" · pay the driver") : t(" · paid");
  const rows: [string, string][] = [[t("Payment"), `${t(paymentMethodText(o))}${payState}`]];
  if (tt.promoTotal) rows.push([t("Automatic savings"), `− ${formatRM(tt.promoTotal)}`]);
  if (tt.sst) rows.push([t("SST {rate}% (taxable items)", { rate: Math.round((tt.taxRate || 0.05) * 100) }), formatRM(tt.sst)]);
  if (tt.pointsAmount) rows.push([t("Points used"), t("{n} pts (− {amount})", { n: tt.pointsUsed, amount: formatRM(tt.pointsAmount) })]);
  if (tt.walletAmount) rows.push([t("Wallet used"), `− ${formatRM(tt.walletAmount)}`]);
  if (o.hold) rows.push([t("Held for weight differences"), `${formatRM(o.hold)}${o.holdReleased || o.adjustments?.length ? t(" · released") : t(" · released after weighing")}`]);
  if (o.finalTotal != null) rows.push([t("Final price after weighing"), formatRM(o.finalTotal)]);
  if (o.pointsCredited) rows.push([t("Points earned"), `+${o.pointsCredited}`]);
  else if (o.pointsToEarn && o.status !== "canceled") rows.push([t("Points to earn"), t("+{n} when delivered", { n: o.pointsToEarn })]);
  if (o.einvoice)
    rows.push([t("e-Invoice"), `${o.einvoice.status === "issued" ? t("Issued") : t("Requested")} · ${o.einvoice.name}${o.einvoice.tin ? ` (TIN ${o.einvoice.tin})` : ""}`]);

  const changed = o.items.filter((i) => (i.outcome && i.outcome !== "as-ordered") || i.actualGrams);
  const mine = (claims ?? []).filter((c) => c.orderId === o.id);
  const subs = o.status !== "delivered" && o.status !== "canceled" ? [...new Set(o.items.map((i) => i.substitution).filter((s): s is NonNullable<typeof s> => !!s))] : [];

  return (
    <section className="card space-y-3" aria-labelledby="extras-title">
      <div className="flex items-center justify-between gap-2">
        <h2 id="extras-title" className="card-title">{t("Payment, refunds & rewards")}</h2>
        {canReportProblem(o) && (
          <Link to={`/account/claims?order=${encodeURIComponent(o.id)}`} className="btn btn-outline btn-sm">{t("Report a problem")}</Link>
        )}
      </div>
      <dl className="space-y-1 text-xs">
        {rows.map(([k, v]) => (
          <div key={k} className="flex justify-between gap-3">
            <dt className="text-stone-500">{k}</dt>
            <dd className="text-right font-semibold">{v}</dd>
          </div>
        ))}
      </dl>
      {changed.length > 0 && (
        <div>
          <p className="text-xs font-bold">{t("Packing changes")}</p>
          <ul className="mt-1 space-y-1 text-xs">
            {changed.map((i, k) => (
              <li key={k}>
                • {i.name.split("|")[0]}:{" "}
                {i.outcome === "unavailable" ? t("unavailable, refunded") : i.outcome === "substituted" ? t("replaced with {name}", { name: i.substituteName ?? "" }) : ""}
                {i.actualGrams ? t("weighed {actual} g (ordered {est} g) → {amount}", { actual: i.actualGrams, est: i.estGrams ?? "", amount: formatRM(i.finalTotal ?? i.lineTotal) }) : ""}
              </li>
            ))}
          </ul>
        </div>
      )}
      {!!o.refunds?.length && (
        <div>
          <p className="text-xs font-bold">{t("Refunds")}</p>
          <ul className="mt-1 space-y-1 text-xs">
            {o.refunds.map((r) => (
              <li key={r.id} className="flex justify-between gap-2">
                <span>{r.id} · {r.reason || t("Refund")} · {r.to === "wallet" ? t("to wallet") : t("to original payment")}</span>
                <span className="font-semibold text-emerald-700">{formatRM(r.amount)} · {t(r.status)}</span>
              </li>
            ))}
          </ul>
        </div>
      )}
      {mine.length > 0 && (
        <div>
          <p className="text-xs font-bold">{t("Problem reports")}</p>
          <ul className="mt-1 space-y-1 text-xs">
            {mine.map((c) => (
              <li key={c.id} className="flex justify-between gap-2">
                <span>{c.id} · {t("{n} item(s)", { n: c.items.length })} · {formatDate(c.createdAt, lang)}{c.reply ? ` · “${c.reply}”` : ""}</span>
                <span className={c.status === "approved" ? "font-semibold text-emerald-700" : c.status === "rejected" ? "font-semibold text-rose-600" : "font-semibold text-amber-700"}>
                  {c.status === "open" ? t("Being reviewed") : c.status === "approved" ? t("Approved · {amount}", { amount: formatRM(c.refundAmount ?? c.amount) }) : t("Not approved")}
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
      {subs.length > 0 && <p className="text-[11px] text-stone-500">{t("If unavailable")}: {subs.map((s) => t(SUB_SHORT[s] ?? s)).join(" / ")}.</p>}
    </section>
  );
}

/** Order number, dates, where, how, payment, items and totals (prototype account.js orderDetailHtml). */
function ItemsAndPayment({ order: o }: { order: Order }) {
  const { t, lang } = useI18n();
  const reorder = useReorder();
  const pickup = o.fulfilment.type === "pickup";
  const delivered = deliveredAt(o);
  const f = o.fulfilment;
  const unpaid = ["unpaid", "pending", "failed"].includes(o.payment.status);
  const where = pickup ? [f.store?.name, f.store?.address].filter(Boolean).join(", ") : f.address ? addressText(f.address) : "";
  const info: [string, string][] = [
    [t("Ordered On"), formatDate(o.createdAt, lang)],
    ...(delivered ? [[t("Delivered On"), formatDate(delivered, lang)] as [string, string]] : []),
    [pickup ? t("Pick Up At") : t("Delivered To"), where || "—"],
    [pickup ? t("Pick Up") : t("Delivery Option"), `${t(methodLabel(f.method))}${f.date ? ` · ${formatDate(f.date, lang)}${f.slot ? `, ${f.slot}` : ""}` : ""}`],
    [t("Payment Option"), unpaid ? t("Unpaid (payment pending)") : o.payment.method || t("Online Banking")],
    [t("Ordered"), t("{n} items", { n: o.items.reduce((n, i) => n + i.qty, 0) })],
  ];

  const orderAll = () =>
    reorder.mutate(o.id, {
      onSuccess: (r) =>
        toast.success(
          r.skipped.length
            ? t("{n} items added to cart. {m} are out of stock.", { n: r.added, m: r.skipped.length })
            : r.added > 1 ? t("{n} items added to cart!", { n: r.added }) : t("{n} item added to cart!", { n: r.added }),
        ),
    });

  return (
    <div>
      <div className="flex items-center gap-3">
        <h2 className="text-lg font-bold">{t("Order No. {id}", { id: o.id.replace("DM-", "") })}</h2>
        <OrderStatusChip status={customerStatusOf(o)} />
      </div>
      <dl className="mt-3 space-y-1 border-y border-stone-100 py-3 text-xs">
        {info.map(([k, v]) => (
          <div key={k} className="flex gap-2">
            <dt className="w-28 shrink-0 text-stone-500">{k}:</dt>
            <dd className="min-w-0 break-words">{v}</dd>
          </div>
        ))}
      </dl>
      <ul className="divide-y divide-stone-100">
        {o.items.map((item, i) => <ItemRow key={i} item={item} order={o} />)}
      </ul>
      <dl className="space-y-1 border-t border-stone-100 pt-3 text-sm">
        <div className="flex justify-between"><dt>{t("Subtotal")}</dt><dd>{formatRM(o.totals.subtotal)}</dd></div>
        {!!o.totals.discount && (
          <div className="flex justify-between"><dt>{t("Discount")}{o.coupon ? ` (${o.coupon})` : ""}</dt><dd>− {formatRM(o.totals.discount)}</dd></div>
        )}
        <div className="flex justify-between"><dt>{t("Delivery")}</dt><dd>{o.totals.shipping ? formatRM(o.totals.shipping) : t("Free")}</dd></div>
        <div className="flex justify-between font-bold"><dt>{t("Total")}</dt><dd>{formatRM(o.totals.total)}</dd></div>
      </dl>
      {o.items.some((i) => i.productId) && (
        <button type="button" className="btn btn-secondary btn-block mt-4" onClick={orderAll} disabled={reorder.isPending}>
          {reorder.isPending && <Spinner />} {t("Order all again")}
        </button>
      )}
      {unpaid && o.status !== "canceled" && (
        <Link to={`/payment/${encodeURIComponent(o.id)}`} className="btn btn-primary btn-block mt-2">{t("Pay now")}</Link>
      )}
    </div>
  );
}

function ItemRow({ item: i, order }: { item: OrderItem; order: Order }) {
  const { t } = useI18n();
  const again = useOrderAgainItem();
  const options = [i.cut, ...(i.addons ?? [])].filter(Boolean).join(", ");
  return (
    <li className="flex items-center gap-3 py-3">
      <ProductImage src={i.image} alt={i.name} className="h-14 w-16 shrink-0 rounded-lg" />
      <div className="min-w-0 flex-1 text-xs">
        <p className="text-sm font-semibold">{i.name}</p>
        <p className="text-stone-500">{i.variant}{options ? ` | ${options}` : ""}</p>
        <p>{t("Qty")}: {i.qty}x</p>
        <p className="font-semibold">{formatRM(i.lineTotal)}</p>
      </div>
      {i.productId && order.status === "delivered" && (
        <Link to={`/product/${encodeURIComponent(i.productId)}?review=1`} className="btn btn-secondary btn-sm self-end">★ {t("Rate & review")}</Link>
      )}
      {i.productId && (
        <button
          type="button"
          className="self-end text-xs font-semibold text-brand-700 hover:underline disabled:opacity-50"
          disabled={again.isPending}
          onClick={() =>
            again.mutate(i, {
              onSuccess: () => toast.success(t("Item added to cart!")),
              onError: (e) => toast.error(e instanceof Error && e.message === "Sorry, out of stock." ? t("Sorry, out of stock.") : errorMessage(e)),
            })
          }
        >
          {t("Order Again")}
        </button>
      )}
    </li>
  );
}
