/* The order detail's cards, as in the prototype (admin-ops.js orderDetail): Refunds and Internal notes in the main
 * column; Customer, Payment (with e-Invoice), Driver and History in the side column. */
import { useRef, useState, type FormEvent } from "react";
import { Link } from "react-router";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import { useI18n } from "@/i18n";
import { formatDate, formatDateTime, formatRM } from "@/lib/format";
import { useAddOrderNote, useAssignDriver, useEinvoiceAction, useRefundOrder } from "../../api";
import { DRIVERS, ORDER_STATUS_LABEL, refundableAmount } from "../../logic";
import type { AdminOrder } from "../../types";
import { DELIVERY_METHOD_LABEL, SectionCard } from "../common";

const newKey = () => crypto.randomUUID();

// ------------------------------------------------------------------ refunds

export function RefundCard({ order, canEdit }: { order: AdminOrder; canEdit: boolean }) {
  const { t, lang } = useI18n();
  const refund = useRefundOrder(order.id);
  const key = useRef(newKey());
  const [amount, setAmount] = useState("");
  const [to, setTo] = useState<"original" | "wallet">("original");
  const [reason, setReason] = useState("");

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const a = Math.round(Number(amount) * 100) / 100;
    if (!(a > 0)) return void toast.error(t("Enter an amount."));
    const max = refundableAmount(order);
    if (a > max + 0.001) return void toast.error(t("You can refund up to {rm}.", { rm: formatRM(max) }));
    refund.mutate({ amount: a, to, reason: reason.trim(), idempotencyKey: key.current }, {
      onSuccess: (r) => {
        toast.success(t(r.to === "wallet" ? "{rm} refunded to wallet." : "{rm} refunded to the original payment method.", { rm: formatRM(r.amount) }));
        key.current = newKey();
        setAmount("");
        setReason("");
      },
      onError: (err) => toast.error(errorMessage(err)),
    });
  };

  return (
    <SectionCard title={t("Refunds")}>
      {order.refunds?.length ? (
        <ul className="mb-3 space-y-1 text-xs">
          {order.refunds.map((r) => (
            <li key={r.id} className="flex justify-between gap-2">
              <span>{r.id} · {r.reason ?? ""} · {r.to === "wallet" ? t("wallet") : t("original payment")} · {formatDateTime(r.at, lang)}</span>
              <strong>{formatRM(r.amount)}</strong>
            </li>
          ))}
        </ul>
      ) : (
        <p className="mb-3 text-xs text-stone-500">{t("No refunds yet.")}</p>
      )}
      {canEdit && (
        <form onSubmit={submit} className="form-row sm:grid-cols-[8rem_10rem_1fr_auto]" noValidate>
          <label className="field">
            <span className="field-label">{t("Amount (RM)")}</span>
            <input className="input" type="number" step="0.01" min="0" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
          </label>
          <label className="field">
            <span className="field-label">{t("Refund to")}</span>
            <select className="input" value={to} onChange={(e) => setTo(e.target.value as "original" | "wallet")}>
              <option value="original">{t("Original payment")}</option>
              <option value="wallet">{t("Wallet (instant)")}</option>
            </select>
          </label>
          <label className="field">
            <span className="field-label">{t("Reason")}</span>
            <input className="input" value={reason} maxLength={200} onChange={(e) => setReason(e.target.value)} placeholder={t("e.g. Goodwill, late delivery")} />
          </label>
          <div className="field">
            <span className="field-label">&nbsp;</span>
            <button className="btn btn-secondary" disabled={refund.isPending}>{t("Refund")}</button>
          </div>
        </form>
      )}
    </SectionCard>
  );
}

// ------------------------------------------------------------------ notes

export function NotesCard({ order, canEdit }: { order: AdminOrder; canEdit: boolean }) {
  const { t, lang } = useI18n();
  const add = useAddOrderNote(order.id);
  const [text, setText] = useState("");
  return (
    <SectionCard title={t("Internal notes")}>
      {order.notes?.length ? (
        <ul className="mb-3 space-y-1 text-xs">
          {order.notes.map((n, i) => (
            <li key={i}><strong>{n.by}</strong> · {formatDateTime(n.at, lang)}: {n.text}</li>
          ))}
        </ul>
      ) : null}
      {canEdit && (
        <form
          className="flex gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            if (!text.trim()) return void toast.error(t("Write a note first."));
            add.mutate(text.trim(), { onSuccess: () => { setText(""); toast.success(t("Note added.")); } });
          }}
        >
          <input className="input" value={text} maxLength={2000} onChange={(e) => setText(e.target.value)} placeholder={t("Visible to staff only")} aria-label={t("Internal note")} />
          <button className="btn btn-outline" disabled={add.isPending}>{t("Add")}</button>
        </form>
      )}
    </SectionCard>
  );
}

// ------------------------------------------------------------------ side column

export function CustomerCard({ order }: { order: AdminOrder }) {
  const { t, lang } = useI18n();
  const f = order.fulfilment;
  const a = f.address;
  const zone = f.zone?.id ?? a?.zone?.id;
  return (
    <SectionCard title={t("Customer")}>
      <p className="text-sm font-semibold">{order.contact.fullName || t("Guest")}</p>
      <p className="text-xs text-stone-600">{order.contact.email}<br />{order.contact.phone}</p>
      <p className="mt-2 text-xs">
        {f.type === "pickup" ? `${t("Pickup")}: ${f.store?.name ?? ""}` : a ? [a.line1, a.line2, a.postcode, a.city].filter(Boolean).join(", ") : ""}
      </p>
      <p className="mt-1 text-xs text-stone-500">
        {t(DELIVERY_METHOD_LABEL[f.type === "pickup" ? "pickup" : f.method] ?? f.method)}
        {zone ? ` · ${t("Zone {z}", { z: zone })}` : ""}
        {f.date ? ` · ${formatDate(f.date, lang)}` : ""}{f.slot ? `, ${f.slot}` : ""}
      </p>
      {f.note && <p className="mt-1 rounded bg-amber-50 p-2 text-xs">{t("Customer note")}: “{f.note}”</p>}
      {(order.customerNotes ?? []).slice(0, 3).map((n, i) => (
        <p key={i} className="mt-1 rounded bg-stone-100 p-2 text-xs">
          <span aria-hidden="true">🔒 </span>{n.text}
          <span className="block text-[10px] text-stone-500">{t("Staff note")} · {n.by}</span>
        </p>
      ))}
      {order.customer && (
        <Link to={`/admin/customers?c=${encodeURIComponent(order.customer.id)}`} className="btn btn-link btn-sm mt-1">{t("Customer profile ›")}</Link>
      )}
    </SectionCard>
  );
}

const PAYMENT_TYPE: Record<string, string> = { fpx: "FPX", card: "CARD", ewallet: "EWALLET", cod: "COD" };

export function PaymentCard({ order, canEdit }: { order: AdminOrder; canEdit: boolean }) {
  const { t } = useI18n();
  const action = useEinvoiceAction(order.id);
  const pm = order.paymentMethod;
  const state = pm?.type === "cod" ? t("Cash on delivery") : ["unpaid", "pending", "failed"].includes(order.payment.status) ? t("Unpaid") : t("Paid");
  const e = order.einvoice;
  return (
    <SectionCard title={t("Payment")}>
      <p className="text-xs">
        {state}
        {pm ? ` · ${PAYMENT_TYPE[pm.type] ?? pm.type.toUpperCase()}${pm.type === "fpx" && pm.bank ? ` (${pm.bank})` : ""}` : ""}
      </p>
      {order.totals.sst ? <p className="text-xs">{t("SST")} {formatRM(order.totals.sst)}</p> : null}
      {order.totals.pointsUsed ? <p className="text-xs">{t("Points used")} {order.totals.pointsUsed}</p> : null}
      {order.totals.walletAmount ? <p className="text-xs">{t("Wallet")} {formatRM(order.totals.walletAmount)}</p> : null}
      {e && (
        <>
          <p className="mt-2 text-xs">
            <strong>{t("e-Invoice {status}", { status: t(e.status) })}</strong><br />
            {e.name} · TIN {e.tin}<br />
            {e.email}
          </p>
          {canEdit && e.status !== "issued" && (
            <button
              type="button"
              className="btn btn-outline btn-sm mt-2"
              disabled={action.isPending}
              onClick={() => action.mutate({ action: "issue" }, { onSuccess: (r) => toast.success(t("e-Invoice {uin} issued.", { uin: r.uin ?? "" })) })}
            >
              {t("Mark e-Invoice issued")}
            </button>
          )}
        </>
      )}
    </SectionCard>
  );
}

export function DriverCard({ order, canEdit }: { order: AdminOrder; canEdit: boolean }) {
  const { t } = useI18n();
  const assign = useAssignDriver(order.id);
  const current = DRIVERS.find((d) => d.name === order.tracking?.driver?.name)?.id;
  const [driver, setDriver] = useState(current ?? DRIVERS[0].id);
  return (
    <SectionCard title={t("Driver")}>
      <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); assign.mutate(driver, { onSuccess: () => toast.success(t("Driver assigned.")) }); }}>
        <select className="input h-9" value={driver} disabled={!canEdit} onChange={(e) => setDriver(e.target.value)} aria-label={t("Driver")}>
          {DRIVERS.map((d) => <option key={d.id} value={d.id}>{d.name} · {d.vehicle}</option>)}
        </select>
        {canEdit && <button className="btn btn-outline btn-sm h-9" disabled={assign.isPending}>{t("Assign")}</button>}
      </form>
    </SectionCard>
  );
}

export function HistoryCard({ order }: { order: AdminOrder }) {
  const { t, lang } = useI18n();
  return (
    <SectionCard title={t("History")}>
      <ul className="space-y-1">
        {[...(order.history ?? [])].reverse().map((h, i) => (
          <li key={i} className="text-xs">
            <strong>{t(ORDER_STATUS_LABEL[h.status])}</strong> · {formatDateTime(h.at, lang)}{h.by ? ` · ${h.by}` : ""}{h.note ? ` · ${h.note}` : ""}
          </li>
        ))}
      </ul>
    </SectionCard>
  );
}
