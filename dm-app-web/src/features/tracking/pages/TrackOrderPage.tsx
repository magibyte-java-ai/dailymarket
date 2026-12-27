import { useEffect, useState, type FormEvent } from "react";
import { Link, useParams, useSearchParams } from "react-router";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import type { OrderSummary } from "@/api/types";
import { LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useActiveOrders, useTracking } from "../api";
import { TrackingPanel } from "../components/TrackingPanel";

const FLOW = ["ordered", "confirmed", "packed", "in_transit", "delivered"] as const;

/** Small progress bar for order lists (prototype tracking.mini()). */
function MiniProgress({ o }: { o: OrderSummary }) {
  const { t } = useI18n();
  if (o.status === "canceled") return <span className="text-[11px] text-rose-600">{t("Canceled")}</span>;
  const pickup = o.fulfilment?.type === "pickup";
  const labels = pickup ? ["Order placed", "Confirmed", "Packed", "Ready for pickup", "Collected"] : ["Order placed", "Confirmed", "Packed", "Out for delivery", "Delivered"];
  const reached = Math.max(0, FLOW.indexOf(o.status as (typeof FLOW)[number]));
  return (
    <span className="flex items-center gap-2">
      <span className="flex gap-0.5" aria-hidden="true">
        {FLOW.map((s, i) => <span key={s} className={cn("h-1.5 w-5 rounded-full", i <= reached ? "bg-brand-600" : "bg-stone-200")} />)}
      </span>
      <span className="text-[11px] text-stone-600">{t(labels[reached])} · {reached + 1}/5</span>
    </span>
  );
}

/** /track (order number + e-mail or mobile, for guests) and /track/:orderId (prototype views/tracking.js #/track). */
export default function TrackOrderPage() {
  const { t } = useI18n();
  const params = useParams();
  const [search, setSearch] = useSearchParams();
  const initial = (params.orderId ?? search.get("order") ?? "").toUpperCase();
  // the contact stays in memory only (no personal data in the URL)
  const [lookup, setLookup] = useState({ id: initial, contact: "" });
  const [order, setOrder] = useState(initial);
  const [contact, setContact] = useState("");
  const [formError, setFormError] = useState("");
  const tracking = useTracking(lookup.id, lookup.contact);
  const active = useActiveOrders();

  useEffect(() => {
    document.title = `${t("Track your order")} | DailyMarket`;
  }, [t]);

  // An order number without a contact that isn't the shopper's own: just ask for the contact.
  const needsContact = isApiError(tracking.error) && tracking.error.reason === "CONTACT_REQUIRED" && !lookup.contact;
  const lookupError = formError || (tracking.isError && !needsContact ? errorMessage(tracking.error) : "");

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    const id = order.trim().toUpperCase();
    const c = contact.trim();
    if (!id || !c) {
      const msg = t("Enter both the order number and your e-mail or mobile number.");
      setFormError(msg);
      toast.error(msg);
      return;
    }
    setFormError("");
    setLookup({ id, contact: c });
    if (!params.orderId) setSearch({ order: id }, { replace: true });
  };

  const result = tracking.data;
  const onTheWay = active.data ?? [];
  return (
    <div className="mx-auto max-w-4xl space-y-5 px-4 py-6">
      <div>
        <h1 className="text-xl font-bold">{t("Track your order")}</h1>
        <p className="mt-1 text-sm text-stone-600">{t("Enter your order number and the e-mail or mobile number you used at checkout.")}</p>
      </div>

      <form onSubmit={onSubmit} noValidate className="card grid gap-3 sm:grid-cols-[1fr_1.4fr_auto]">
        <label className="field">
          <span className="field-label">{t("Order number")}</span>
          <input name="order" value={order} onChange={(e) => setOrder(e.target.value)} placeholder="e.g. DM-888805" autoComplete="off" className="input font-mono uppercase" />
        </label>
        <label className="field">
          <span className="field-label">{t("E-mail or mobile number")}</span>
          <input name="contact" value={contact} onChange={(e) => setContact(e.target.value)} placeholder="e.g. dailymart@gmail.com" autoComplete="email" className="input" />
        </label>
        <div className="field">
          <span className="field-label" aria-hidden="true">&nbsp;</span>
          <button className="btn btn-primary" disabled={tracking.isFetching}>{t("Track")}</button>
        </div>
        {lookupError && !result && <p className="field-error sm:col-span-3" role="alert">{lookupError}</p>}
      </form>

      {tracking.isLoading && <LoadingBlock label={t("Finding your order…")} />}
      {result && <TrackingPanel info={result} owner={!lookup.contact} />}
      {!result && onTheWay.length > 0 && (
        <section className="card">
          <h2 className="card-title">{t("Your orders on the way")}</h2>
          <ul className="mt-3 divide-y divide-stone-100">
            {onTheWay.map((o) => (
              <li key={o.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
                <span>
                  <span className="font-semibold">{o.id}</span>
                  <span className="block"><MiniProgress o={o} /></span>
                </span>
                <Link to={`/account/orders/${encodeURIComponent(o.id)}`} className="btn btn-secondary btn-sm">{t("Track")}</Link>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}
