/* Order tracking panel on the order page (prototype tracking.js panel): status headline + estimate, tracking number,
 * progress steps, driver + live map while out for delivery, order updates timeline, delivery details and actions
 * (cancel before packing, receipt, help, report a problem). Built from the Order itself (orders.get). */
import { useState } from "react";
import { Link } from "react-router";
import { Check, Package, X } from "lucide-react";
import { toast } from "sonner";
import { WHATSAPP_URL } from "@/lib/config";
import type { Order, OrderHistoryEntry, OrderStatus } from "@/api/types";
import { Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useReceipt } from "../api";
import { FLOW, stepLabel } from "../status";
import { CancelOrderDialog } from "./CancelOrderDialog";
import { formatDay, formatTime } from "./parts";

const HELP_WA = WHATSAPP_URL;
const DEFAULT_STORE = { name: "DailyMart Mont Kiara", address: "D-G-08, 10 Mont Kiara, 50480 Kuala Lumpur, Malaysia", hours: "Mon – Sun, 10am – 8pm" };

export const METHOD_LABEL: Record<string, string> = {
  standard: "Normal Delivery", express: "Express Delivery", scheduled: "Scheduled Delivery", special: "Special Delivery", pickup: "Self Pickup",
};
export const methodLabel = (m: string) => METHOD_LABEL[m] ?? m;

const isPickup = (o: Order) => o.fulfilment.type === "pickup";
const storeFor = (o: Order) => o.fulfilment.store ?? DEFAULT_STORE;
const at = (o: Order, s: OrderStatus) => [...(o.history ?? [])].reverse().find((h) => h.status === s)?.at ?? null;
const isUnpaid = (o: Order) => ["unpaid", "pending", "failed"].includes(o.payment.status);
/** The refund made when the shopper canceled a paid order. */
const cancelRefund = (o: Order) => (o.refunds ?? []).find((r) => /cancel/i.test(r.reason ?? ""));
const myDate = (ymd: string) => new Date(`${ymd}T12:00:00+08:00`).toISOString();
const todayYmd = () => new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kuala_Lumpur" }).format(new Date());

function useLongDay() {
  const { lang } = useI18n();
  return (ymd: string) =>
    new Intl.DateTimeFormat(lang === "zh" ? "zh-MY" : lang === "ms" ? "ms-MY" : "en-GB", { weekday: "long", day: "numeric", month: "short", timeZone: "Asia/Kuala_Lumpur" }).format(new Date(myDate(ymd)));
}

/** "Arriving today", "Estimated delivery · Wednesday 26 Nov, 9 am – 6 pm"… */
function useEstimate(o: Order): { title: string; text: string } {
  const { t, lang } = useI18n();
  const longDay = useLongDay();
  const pickup = isPickup(o);
  if (o.status === "canceled") {
    const r = cancelRefund(o);
    return {
      title: t("Order canceled"),
      text: r
        ? r.status === "processing"
          ? t("Refund of {amount} in progress (3–7 working days).", { amount: formatRM(r.amount) })
          : t("Refund of {amount} completed.", { amount: formatRM(r.amount) })
        : t("This order will not be delivered."),
    };
  }
  if (o.status === "delivered") {
    const when = at(o, "delivered");
    return { title: t(pickup ? "Collected" : "Delivered"), text: when ? `${formatDay(when, lang)}, ${formatTime(when, lang)}` : "" };
  }
  const f = o.fulfilment;
  if (pickup)
    return {
      title: t(o.status === "in_transit" ? "Ready for pickup" : "Pickup"),
      text: `${f.date ? longDay(f.date) : t("Pickup day")}${f.slot ? `, ${f.slot}` : ""} · ${storeFor(o).name}`,
    };
  if (f.method === "express") return { title: t(o.status === "in_transit" ? "Arriving soon" : "Arriving today"), text: t("Within 4 hours of dispatch") };
  const tomorrow = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kuala_Lumpur" }).format(new Date(new Date(o.createdAt).getTime() + 864e5));
  const date = f.date || (o.status === "in_transit" ? todayYmd() : tomorrow);
  const today = date === todayYmd();
  return {
    title: t(o.status === "in_transit" && today ? "Arriving today" : o.status === "in_transit" ? "On the way" : "Estimated delivery"),
    text: `${today ? t("Today") : longDay(date)}, ${f.slot || "9 am – 6 pm"}`,
  };
}

/** Simulated live position while out for delivery (real: the driver app's GPS through the tracking API). */
function live(o: Order) {
  const out = at(o, "in_transit");
  const mins = out ? (Date.now() - new Date(out).getTime()) / 60000 : 0;
  const progress = Math.min(0.92, Math.max(0.08, mins / 120));
  const km = Math.max(0.4, (1 - progress) * 9.5);
  return { progress, km: km.toFixed(1), minutes: Math.max(3, Math.round(km * 3.2 + 2)) };
}

export function OrderTrackingPanel({ order: o }: { order: Order }) {
  const { t } = useI18n();
  const est = useEstimate(o);
  const receipt = useReceipt();
  const [canceling, setCanceling] = useState(false);
  const tr = o.tracking;
  const pickup = isPickup(o);
  const canceled = o.status === "canceled";
  const driver = o.status === "in_transit" && !pickup ? tr?.driver : null;
  const lv = driver ? live(o) : null;
  const help = `${HELP_WA}?text=${encodeURIComponent(`Hi DailyMarket, I need help with order ${o.id}.`)}`;

  const copy = async (text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      toast.success(t("Copied."));
    } catch {
      toast(text);
    }
  };

  const openReceipt = () => {
    // open the tab inside the click so pop-up blockers allow it, then point it at the receipt
    const win = window.open("", "_blank");
    receipt.mutate(o.id, {
      onSuccess: (r) => {
        if (!r.url) return win?.close();
        if (win) win.location.href = r.url;
        else window.location.assign(r.url);
      },
      onError: () => win?.close(),
    });
  };

  return (
    <section className="card space-y-5" aria-labelledby={`trk-${o.id}`}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">{t("Order {id}", { id: o.id })}</p>
          <h2 id={`trk-${o.id}`} className={cn("mt-0.5 text-xl font-bold", canceled && "text-rose-700")}>{est.title}</h2>
          <p className="text-sm text-stone-700">{est.text}</p>
          {lv && <p className="mt-1 text-sm font-semibold text-brand-700">{t("{km} km away · about {m} min", { km: lv.km, m: lv.minutes })}</p>}
        </div>
        {tr && (
          <div className="rounded-lg bg-stone-50 px-3 py-2 text-xs">
            <p className="text-stone-500">{t("Tracking no.")}</p>
            <p className="flex items-center gap-2 font-mono font-semibold">
              {tr.number}
              <button type="button" onClick={() => void copy(tr.number)} className="btn btn-link btn-sm h-auto text-[11px]">{t("Copy")}</button>
            </p>
            {tr.collectionCode && o.status === "in_transit" && (
              <p className="mt-1 text-stone-500">{t("Collection code")} <strong className="text-base text-stone-900">{tr.collectionCode}</strong></p>
            )}
          </div>
        )}
      </div>

      {canceled && (
        <p className="flex items-center gap-1 rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-700">
          <X className="inline size-4" /> {t("This order was canceled.")}
        </p>
      )}

      <Stepper order={o} />

      {driver && lv && (
        <div className="grid gap-4 md:grid-cols-[1fr_16rem]">
          <div>
            <RouteMap progress={lv.progress} />
            <p className="mt-1 text-[11px] text-stone-500">{t("Live location · updated just now")}</p>
          </div>
          <div className="rounded-xl border border-stone-200 p-4">
            <p className="text-xs text-stone-500">{t("Your driver")}</p>
            <div className="mt-2 flex items-center gap-3">
              <span className="flex size-11 items-center justify-center rounded-full bg-brand-50 text-lg font-bold text-brand-700">{driver.name[0]}</span>
              <span>
                <span className="block font-semibold">{driver.name}</span>
                <span className="block text-xs text-stone-500">{driver.vehicle}</span>
              </span>
            </div>
            <div className="mt-3 grid grid-cols-2 gap-2">
              <a href={`tel:${driver.phone.replace(/\D/g, "")}`} className="btn btn-secondary btn-sm">{t("Call")}</a>
              <a href={`${HELP_WA}?text=${encodeURIComponent(`Hi, about order ${o.id}`)}`} target="_blank" rel="noopener noreferrer" className="btn btn-outline btn-sm">{t("Message")}</a>
            </div>
            <p className="mt-3 text-[11px] text-stone-500">{t("Chilled and frozen items travel in insulated boxes with ice packs.")}</p>
          </div>
        </div>
      )}

      <div className="grid gap-5 md:grid-cols-2">
        <div>
          <h3 className="text-sm font-bold">{t("Order updates")}</h3>
          <div className="mt-3"><Timeline order={o} /></div>
        </div>
        <div className="space-y-3 text-sm">
          <h3 className="font-bold">{t(pickup ? "Pickup details" : "Delivery details")}</h3>
          <DeliveryDetails order={o} />
          <div className="flex flex-wrap gap-2 pt-1">
            {o.canCancel && (
              <button type="button" onClick={() => setCanceling(true)} className="btn btn-outline btn-sm text-rose-600 hover:border-rose-400 hover:text-rose-700">
                {t("Cancel order")}
              </button>
            )}
            <button type="button" onClick={openReceipt} disabled={receipt.isPending} className="btn btn-outline btn-sm">
              {receipt.isPending ? <Spinner className="size-3.5" /> : <Package className="size-3.5" />} {t("Receipt")}
            </button>
            <a href={help} target="_blank" rel="noopener noreferrer" className="btn btn-outline btn-sm">{t("Need help?")}</a>
            {o.status === "delivered" && <Link to="/contact" className="btn btn-ghost btn-sm">{t("Report a problem")}</Link>}
          </div>
          {!o.canCancel && !["delivered", "canceled"].includes(o.status) && (
            <p className="text-[11px] text-stone-500">{t("Already packed, so it can't be canceled online. Chat with us if you need a change.")}</p>
          )}
        </div>
      </div>
      {canceling && <CancelOrderDialog order={o} onClose={() => setCanceling(false)} />}
    </section>
  );
}

function Stepper({ order: o }: { order: Order }) {
  const { t, lang } = useI18n();
  const pickup = isPickup(o);
  const canceled = o.status === "canceled";
  const reached = canceled ? Math.max(0, ...(o.history ?? []).map((h) => FLOW.indexOf(h.status))) : FLOW.indexOf(o.status);
  const steps = FLOW.map((s, i) => ({
    id: s,
    label: stepLabel(s, pickup),
    done: i <= reached && !canceled,
    current: i === reached && !canceled,
    at: at(o, s) ?? (i === 0 ? o.createdAt : null),
  }));
  return (
    <ol className="grid grid-cols-5 gap-1" aria-label={t("Order progress")}>
      {steps.map((x, i) => {
        const state = canceled ? (x.at ? "done-muted" : "todo") : x.current ? "current" : x.done ? "done" : "todo";
        const next = steps[i + 1];
        return (
          <li key={x.id} className="relative flex flex-col items-center text-center" aria-current={x.current ? "step" : undefined}>
            {next && <span className={cn("absolute left-1/2 top-3.5 h-0.5 w-full", next.done && !canceled ? "bg-brand-600" : "bg-stone-200")} aria-hidden="true" />}
            <span
              className={cn(
                "relative z-10 flex size-7 items-center justify-center rounded-full text-xs font-bold",
                state === "done" ? "bg-brand-600 text-white" : state === "current" ? "bg-white text-brand-700 ring-2 ring-brand-600" : state === "done-muted" ? "bg-stone-300 text-white" : "bg-stone-100 text-stone-400",
              )}
            >
              {state === "done" || state === "done-muted" ? <Check className="size-3.5" /> : i + 1}
            </span>
            <span className={cn("mt-1.5 text-[11px] font-semibold leading-tight", state === "current" ? "text-brand-700" : state === "todo" ? "text-stone-400" : "text-stone-800")}>{t(x.label)}</span>
            <span className="text-[10px] text-stone-500">
              {x.at && (x.done || state === "done-muted") ? (
                <>
                  {formatDay(x.at, lang)}
                  <br className="sm:hidden" /> {formatTime(x.at, lang)}
                </>
              ) : (
                " "
              )}
            </span>
          </li>
        );
      })}
    </ol>
  );
}

/** Event text for the timeline (prototype tracking.js describe). */
function useDescribe(o: Order) {
  const { t } = useI18n();
  const pickup = isPickup(o);
  const store = storeFor(o);
  const addr = o.fulfilment.address;
  return (h: OrderHistoryEntry): [string, string] => {
    switch (h.status) {
      case "ordered":
        return [t("Order placed"), isUnpaid(o) ? t("We received order {id} — waiting for payment.", { id: o.id }) : t("We received order {id} and your payment.", { id: o.id })];
      case "confirmed":
        return [t("Order confirmed"), t("The store accepted your order and is preparing it.")];
      case "packed":
        return [t("Packed"), t("Your items were cut, cleaned and packed at {store}.", { store: store.name })];
      case "in_transit":
        return pickup
          ? [t("Ready for pickup"), t("Show collection code {code} at {store}.", { code: o.tracking?.collectionCode ?? "—", store: store.name })]
          : [t("Out for delivery"), o.tracking?.driver ? t("{name} ({vehicle}) is on the way.", { name: o.tracking.driver.name, vehicle: o.tracking.driver.vehicle ?? "" }) : t("Your order is on the way.")];
      case "delivered":
        return pickup
          ? [t("Collected"), t("Collected at {store}.", { store: store.name })]
          : [t("Delivered"), t("Delivered to {where}.", { where: [addr?.line1, addr?.postcode].filter(Boolean).join(", ") || t("your address") })];
      case "canceled":
        return [
          t("Canceled"),
          h.by === "customer"
            ? h.note ? t("You canceled this order: {note}", { note: h.note }) : t("You canceled this order.")
            : h.note ? t("Canceled by DailyMarket: {note}", { note: h.note }) : t("Canceled by DailyMarket."),
        ];
      default:
        return [h.status, ""];
    }
  };
}

function Timeline({ order: o }: { order: Order }) {
  const { t, lang } = useI18n();
  const describe = useDescribe(o);
  const events = (o.history ?? []).map((h) => ({ at: h.at, text: describe(h) }));
  const r = cancelRefund(o);
  if (r) events.push({ at: r.at, text: [t("Refund started"), t("{amount} back to your original payment method in 3–7 working days.", { amount: formatRM(r.amount) })] });
  events.sort((a, b) => new Date(b.at).getTime() - new Date(a.at).getTime());
  return (
    <ol className="relative space-y-4 border-l-2 border-stone-200 pl-5">
      {events.map((e, i) => (
        <li key={`${e.at}-${i}`} className="relative">
          <span className={cn("absolute -left-[1.6rem] top-1 size-3 rounded-full ring-4 ring-white", i === 0 ? (o.status === "canceled" ? "bg-rose-500" : "bg-brand-600") : "bg-stone-300")} />
          <p className={cn("text-sm font-semibold", i > 0 && "text-stone-700")}>{e.text[0]}</p>
          <p className="text-xs text-stone-600">{e.text[1]}</p>
          <p className="text-[11px] text-stone-400">{formatDay(e.at, lang)}, {formatTime(e.at, lang)}</p>
        </li>
      ))}
    </ol>
  );
}

function DeliveryDetails({ order: o }: { order: Order }) {
  const { t } = useI18n();
  const f = o.fulfilment;
  const s = storeFor(o);
  const a = f.address;
  const rows: [string, string | null | undefined][] = isPickup(o)
    ? [["Store", `${s.name}, ${s.address}`], ["Hours", s.hours], ["Name", o.contact.fullName]]
    : [
        ["Deliver to", a ? [a.line1, a.city, a.postcode].filter(Boolean).join(", ") : null],
        ["Recipient", [a?.fullName ?? o.contact.fullName, a?.phone ?? o.contact.phone].filter(Boolean).join(" · ")],
        ["Method", `${t(methodLabel(f.method))}${f.slot ? ` · ${f.slot}` : ""}`],
        ["Zone", f.zone ? [f.zone.id, f.zone.name].filter(Boolean).join(" · ") : null],
      ];
  return (
    <dl className="space-y-1.5 text-xs">
      {rows.filter(([, v]) => v).map(([k, v]) => (
        <div key={k} className="flex gap-2">
          <dt className="w-20 shrink-0 text-stone-500">{t(k)}</dt>
          <dd>{v}</dd>
        </div>
      ))}
    </dl>
  );
}

/** Stylised map: store → route → home, with the van at the current progress (prototype tracking.js map). */
function RouteMap({ progress }: { progress: number }) {
  const { t } = useI18n();
  const pts: [number, number][] = [[40, 170], [140, 170], [140, 90], [300, 90], [300, 140], [470, 140], [470, 60], [560, 60]];
  const seg = pts.slice(1).map((p, i) => Math.hypot(p[0] - pts[i][0], p[1] - pts[i][1]));
  let rest = seg.reduce((a, b) => a + b, 0) * progress;
  let pos = pts[0];
  for (let i = 0; i < seg.length; i++) {
    if (rest <= seg[i]) {
      const f = rest / seg[i];
      pos = [pts[i][0] + (pts[i + 1][0] - pts[i][0]) * f, pts[i][1] + (pts[i + 1][1] - pts[i][1]) * f];
      break;
    }
    rest -= seg[i];
  }
  const line = pts.map((p) => p.join(",")).join(" ");
  return (
    <svg viewBox="0 0 600 230" className="h-44 w-full rounded-xl bg-stone-50 md:h-52" role="img" aria-label={t("Map: your order is on the way")}>
      {[30, 60, 90, 120, 150, 180, 210].map((y) => <line key={`h${y}`} x1="0" y1={y} x2="600" y2={y} stroke="#e7e5e4" strokeWidth={y % 60 === 30 ? 8 : 3} />)}
      {[60, 140, 220, 300, 380, 470, 540].map((x) => <line key={`v${x}`} x1={x} y1="0" x2={x} y2="230" stroke="#e7e5e4" strokeWidth={x % 160 === 140 ? 8 : 3} />)}
      <polyline points={line} fill="none" stroke="#9bcfcf" strokeWidth="6" strokeLinecap="round" strokeLinejoin="round" />
      <polyline points={line} fill="none" stroke="#098080" strokeWidth="6" strokeLinecap="round" strokeLinejoin="round" strokeDasharray={`${Math.round(progress * 1000)} 2000`} />
      <circle cx="40" cy="170" r="9" fill="#fff" stroke="#098080" strokeWidth="3" />
      <text x="40" y="200" fontSize="12" textAnchor="middle" fill="#57534e">{t("Store")}</text>
      <circle cx="560" cy="60" r="10" fill="#fd5001" />
      <circle cx="560" cy="60" r="4" fill="#fff" />
      <text x="560" y="40" fontSize="12" textAnchor="middle" fill="#57534e">{t("You")}</text>
      <g transform={`translate(${pos[0].toFixed(0)},${pos[1].toFixed(0)})`}>
        <circle r="16" fill="#098080" opacity=".18" />
        <circle r="11" fill="#098080" />
        <path d="M-5 2h8v-5h-8zM3 -1h3l2 3v2h-5z" fill="#fff" />
      </g>
    </svg>
  );
}
