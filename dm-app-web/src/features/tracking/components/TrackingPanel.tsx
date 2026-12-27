import { useState } from "react";
import { Link } from "react-router";
import { Check, Package, X } from "lucide-react";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import { useAuth } from "@/auth/AuthProvider";
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useCancelTrackedOrder } from "../api";
import type { TrackingInfo } from "../types";

const TZ = "Asia/Kuala_Lumpur";
/** "Tue 25 Nov" and "9:05 am", like the prototype's tracking view. */
export const fmtDay = (iso: string) => new Date(iso).toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short", timeZone: TZ });
export const fmtTime = (iso: string) => new Date(iso).toLocaleTimeString("en-GB", { hour: "numeric", minute: "2-digit", hour12: true, timeZone: TZ });

const CANCEL_REASONS = ["Ordered by mistake", "Want to change items or size", "Delivery time doesn't suit me", "Found a better price", "Other"];

/**
 * Full tracking panel (prototype views/tracking.js panel()): status headline + estimate, tracking number, progress
 * steps, driver card with live location, order updates, delivery details and actions.
 * `owner` = the shopper's own order (account or the cart that placed it); otherwise opened with the contact (guest).
 */
export function TrackingPanel({ info, owner }: { info: TrackingInfo; owner: boolean }) {
  const { t } = useI18n();
  const { isLoggedIn, isAdmin } = useAuth();
  const [confirm, setConfirm] = useState(false);
  const canceled = info.status === "canceled";
  const pickup = info.fulfilmentType === "pickup";
  const tr = info.tracking;
  const driver = !pickup && info.status === "in_transit" ? tr?.driver : null;
  const help = `${info.help.whatsapp}?text=${encodeURIComponent(`Hi DailyMarket, I need help with order ${info.orderId}.`)}`;
  const canCancel = info.canCancel && owner && isLoggedIn && !isAdmin;
  const copy = async (text: string) => {
    try {
      await navigator.clipboard.writeText(text);
      toast.success(t("Copied."));
    } catch {
      toast.success(text);
    }
  };

  return (
    <section className="card space-y-5" aria-labelledby={`trk-${info.orderId}`}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <p className="text-xs font-semibold uppercase tracking-wide text-stone-500">{t("Order")} {info.orderId}</p>
          <h2 id={`trk-${info.orderId}`} className={cn("mt-0.5 text-xl font-bold", canceled && "text-rose-700")}>{t(info.estimate.title)}</h2>
          <p className="text-sm text-stone-700">{info.estimate.text}</p>
          {info.live && <p className="mt-1 text-sm font-semibold text-brand-700">{t("{km} km away · about {m} min", { km: info.live.distanceKm.toFixed(1), m: info.live.etaMinutes })}</p>}
        </div>
        {tr && (
          <div className="rounded-lg bg-stone-50 px-3 py-2 text-xs">
            <p className="text-stone-500">{t("Tracking no.")}</p>
            <p className="flex items-center gap-2 font-mono font-semibold">
              {tr.number}
              <button type="button" onClick={() => void copy(tr.number)} className="btn btn-link btn-sm h-auto text-[11px]">{t("Copy")}</button>
            </p>
            {tr.collectionCode && info.status === "in_transit" && (
              <p className="mt-1 text-stone-500">{t("Collection code")} <strong className="text-base text-stone-900">{tr.collectionCode}</strong></p>
            )}
          </div>
        )}
      </div>

      {canceled && <p className="rounded-lg bg-rose-50 px-3 py-2 text-sm text-rose-700"><X className="inline size-4" /> {t("This order was canceled.")}</p>}

      <Stepper info={info} />

      {driver && (
        <div className="grid gap-4 md:grid-cols-[1fr_16rem]">
          <div>
            <RouteMap progress={info.live?.progress ?? 0.5} />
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
              <a href={`${info.help.whatsapp}?text=${encodeURIComponent(`Hi, about order ${info.orderId}`)}`} target="_blank" rel="noopener noreferrer" className="btn btn-outline btn-sm">{t("Message")}</a>
            </div>
            <p className="mt-3 text-[11px] text-stone-500">{t("Chilled and frozen items travel in insulated boxes with ice packs.")}</p>
          </div>
        </div>
      )}

      <div className="grid gap-5 md:grid-cols-2">
        <div>
          <h3 className="text-sm font-bold">{t("Order updates")}</h3>
          <ol className="relative mt-3 space-y-4 border-l-2 border-stone-200 pl-5">
            {info.events.map((e, i) => (
              <li key={`${e.status}-${e.at}-${i}`} className="relative">
                <span className={cn("absolute -left-[1.6rem] top-1 size-3 rounded-full ring-4 ring-white", i === 0 ? (canceled ? "bg-rose-500" : "bg-brand-600") : "bg-stone-300")} />
                <p className={cn("text-sm font-semibold", i > 0 && "text-stone-700")}>{t(e.title)}</p>
                <p className="text-xs text-stone-600">{e.text}</p>
                <p className="text-[11px] text-stone-400">{fmtDay(e.at)}, {fmtTime(e.at)}</p>
              </li>
            ))}
          </ol>
        </div>
        <div className="space-y-3 text-sm">
          <h3 className="font-bold">{pickup ? t("Pickup details") : t("Delivery details")}</h3>
          <Details info={info} />
          <div className="flex flex-wrap gap-2 pt-1">
            {canCancel && (
              <button type="button" onClick={() => setConfirm(true)} className="btn btn-outline btn-sm text-rose-600 hover:border-rose-400 hover:text-rose-700">{t("Cancel order")}</button>
            )}
            <button type="button" onClick={() => window.print()} className="btn btn-outline btn-sm"><Package className="size-3.5" /> {t("Receipt")}</button>
            <a href={help} target="_blank" rel="noopener noreferrer" className="btn btn-outline btn-sm">{t("Need help?")}</a>
            {owner && info.status === "delivered" && <Link to="/contact" className="btn btn-ghost btn-sm">{t("Report a problem")}</Link>}
          </div>
          {!info.canCancel && !["delivered", "canceled"].includes(info.status) && (
            <p className="text-[11px] text-stone-500">{t("Already packed, so it can't be canceled online. Chat with us if you need a change.")}</p>
          )}
        </div>
      </div>
      {canCancel && <CancelDialog info={info} open={confirm} onOpenChange={setConfirm} />}
    </section>
  );
}

/** "Cancel order DM-…?" with a reason (prototype tracking.confirmCancel). */
function CancelDialog({ info, open, onOpenChange }: { info: TrackingInfo; open: boolean; onOpenChange: (o: boolean) => void }) {
  const { t } = useI18n();
  const [reason, setReason] = useState(CANCEL_REASONS[0]);
  const cancel = useCancelTrackedOrder(info.orderId);
  const paid = info.payment?.status === "paid";
  return (
    <AlertDialog open={open} onOpenChange={onOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{t("Cancel order {id}?", { id: info.orderId })}</AlertDialogTitle>
          <AlertDialogDescription>
            {paid && info.total != null
              ? t("We'll refund {x} to your original payment method within 3–7 working days.", { x: formatRM(info.total) })
              : t("Nothing has been charged for this order.")}
          </AlertDialogDescription>
        </AlertDialogHeader>
        <label className="field">
          <span className="field-label">{t("Reason")}</span>
          <select className="input" value={reason} onChange={(e) => setReason(e.target.value)}>
            {CANCEL_REASONS.map((r) => <option key={r} value={r}>{t(r)}</option>)}
          </select>
        </label>
        <AlertDialogFooter>
          <AlertDialogCancel>{t("Keep order")}</AlertDialogCancel>
          <button
            type="button"
            className="btn btn-danger"
            disabled={cancel.isPending}
            onClick={() =>
              cancel.mutate(reason, {
                onSuccess: (r) => {
                  toast.success(r?.message ?? t("Order {id} canceled.", { id: info.orderId }));
                  onOpenChange(false);
                },
                onError: (e) => toast.error(errorMessage(e)),
              })
            }
          >
            {t("Cancel order")}
          </button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}

function Details({ info }: { info: TrackingInfo }) {
  const { t } = useI18n();
  const d = info.details ?? {};
  const rows: [string, string | null | undefined][] =
    info.fulfilmentType === "pickup"
      ? [["Store", d.store ? `${d.store.name}, ${d.store.address}` : null], ["Hours", d.store?.hours], ["Name", d.name]]
      : [["Deliver to", d.address], ["Recipient", d.recipient], ["Method", d.method], ["Zone", d.zone]];
  return (
    <dl className="space-y-1.5 text-xs">
      {rows.filter(([, v]) => v).map(([k, v]) => (
        <div key={k} className="flex gap-2"><dt className="w-20 shrink-0 text-stone-500">{t(k)}</dt><dd>{v}</dd></div>
      ))}
    </dl>
  );
}

/** The five steps; a canceled order shows the steps it reached in grey. */
function Stepper({ info }: { info: TrackingInfo }) {
  const { t } = useI18n();
  const canceled = info.status === "canceled";
  return (
    <ol className="grid grid-cols-5 gap-1" aria-label={t("Order progress")}>
      {info.steps.map((s, i) => {
        const state = canceled ? (s.at ? "muted" : "todo") : s.current ? "current" : s.done ? "done" : "todo";
        const next = info.steps[i + 1];
        return (
          <li key={s.id} className="relative flex flex-col items-center text-center" aria-current={s.current ? "step" : undefined}>
            {next && <span className={cn("absolute left-1/2 top-3.5 h-0.5 w-full", next.done && !canceled ? "bg-brand-600" : "bg-stone-200")} aria-hidden="true" />}
            <span className={cn(
              "relative z-10 flex size-7 items-center justify-center rounded-full text-xs font-bold",
              state === "done" ? "bg-brand-600 text-white" : state === "current" ? "bg-white text-brand-700 ring-2 ring-brand-600" : state === "muted" ? "bg-stone-300 text-white" : "bg-stone-100 text-stone-400",
            )}>
              {state === "done" || state === "muted" ? <Check className="size-3.5" /> : i + 1}
            </span>
            <span className={cn("mt-1.5 text-[11px] font-semibold leading-tight", state === "current" ? "text-brand-700" : state === "todo" ? "text-stone-400" : "text-stone-800")}>{t(s.label)}</span>
            <span className="text-[10px] text-stone-500">
              {s.at && (s.done || state === "muted") ? <>{fmtDay(s.at)}<br className="sm:hidden" /> {fmtTime(s.at)}</> : " "}
            </span>
          </li>
        );
      })}
    </ol>
  );
}

/** Stylised map: store → route → home, with the van at the current progress (prototype tracking.js map()). */
function RouteMap({ progress }: { progress: number }) {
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
    <svg viewBox="0 0 600 230" className="h-44 w-full rounded-xl bg-stone-50 md:h-52" role="img" aria-label="Map: your order is on the way">
      {[30, 60, 90, 120, 150, 180, 210].map((y) => <line key={`h${y}`} x1="0" y1={y} x2="600" y2={y} stroke="#e7e5e4" strokeWidth={y % 60 === 30 ? 8 : 3} />)}
      {[60, 140, 220, 300, 380, 470, 540].map((x) => <line key={`v${x}`} x1={x} y1="0" x2={x} y2="230" stroke="#e7e5e4" strokeWidth={x % 160 === 140 ? 8 : 3} />)}
      <polyline points={line} fill="none" stroke="#9bcfcf" strokeWidth="6" strokeLinecap="round" strokeLinejoin="round" />
      <polyline points={line} fill="none" stroke="#098080" strokeWidth="6" strokeLinecap="round" strokeLinejoin="round" strokeDasharray={`${Math.round(progress * 1000)} 2000`} />
      <circle cx="40" cy="170" r="9" fill="#fff" stroke="#098080" strokeWidth="3" />
      <text x="40" y="200" fontSize="12" textAnchor="middle" fill="#57534e">Store</text>
      <circle cx="560" cy="60" r="10" fill="#fd5001" />
      <circle cx="560" cy="60" r="4" fill="#fff" />
      <text x="560" y="40" fontSize="12" textAnchor="middle" fill="#57534e">You</text>
      <g transform={`translate(${pos[0].toFixed(0)},${pos[1].toFixed(0)})`}>
        <circle r="16" fill="#098080" opacity=".18" />
        <circle r="11" fill="#098080" />
        <path d="M-5 2h8v-5h-8zM3 -1h3l2 3v2h-5z" fill="#fff" />
      </g>
    </svg>
  );
}
