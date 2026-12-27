import { useEffect, type ReactNode } from "react";
import { Link } from "react-router";
import { useFormContext, useWatch } from "react-hook-form";
import type { Address, Fulfilment, Totals } from "@/api/types";
import { Spinner } from "@/components/common/states";
import { dayLabel } from "@/features/delivery/calendar";
import { usePaymentMethods } from "@/features/payment/api";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { METHOD_LABEL, type CheckoutValues } from "../schema";
import { TextField, useFieldError } from "./Field";

function Block({ title, onEdit, children }: { title: string; onEdit: () => void; children: ReactNode }) {
  const { t } = useI18n();
  return (
    <div className="border-b border-stone-100 py-4 first:pt-0">
      <div className="flex items-center justify-between">
        <p className="text-sm font-semibold">{title}</p>
        <button type="button" onClick={onEdit} className="text-xs font-semibold text-brand-700 hover:underline">{t("Edit")}</button>
      </div>
      <div className="mt-1 text-xs leading-relaxed text-stone-700">{children}</div>
    </div>
  );
}

/** Step 2 (prototype views/checkout.js reviewStep()): contact, deliver-to / pick up, payment method, e-Invoice, consent. */
export function ReviewStep({ fulfilment, addresses, totals, onEdit }: { fulfilment: Fulfilment | null; addresses: Address[] | undefined; totals: Totals | null | undefined; onEdit: () => void }) {
  const { t, lang } = useI18n();
  const { control } = useFormContext<CheckoutValues>();
  const v = useWatch({ control }) as CheckoutValues;
  const saved = addresses?.find((a) => a.id === v.addressId);
  const a = fulfilment?.address ?? saved ?? v.address;
  const label = t(METHOD_LABEL[v.method] ?? v.method);
  // "Normal Delivery · arrives Tue 1 Dec", "Express Delivery · today, within 4 hours", "Scheduled Delivery · Wed 2 Dec, Morning (9 am – 1 pm)"
  const whenText =
    v.method === "express"
      ? `${label} · ${t("today, within 4 hours")}`
      : v.method === "standard"
        ? `${label}${fulfilment?.date ? ` · ${t("arrives {d}", { d: dayLabel(fulfilment.date, lang) })}` : ""}`
        : `${label} · ${v.date ? dayLabel(v.date, lang) : ""}, ${v.slot}`;
  const zone = fulfilment?.zone ?? saved?.zone;

  return (
    <div>
      <Block title={t("Contact")} onEdit={onEdit}>
        {v.contact.phone}<br />{v.contact.email}
      </Block>
      {v.fulfil === "pickup" ? (
        <Block title={t("Pick Up")} onEdit={onEdit}>
          {fulfilment?.store?.name}<br />{fulfilment?.store?.address}<br />
          {v.pickup.date ? dayLabel(v.pickup.date, lang) : ""}, {v.pickup.slot}
        </Block>
      ) : (
        <Block title={t("Deliver to")} onEdit={onEdit}>
          {[a.line1, a.line2].filter(Boolean).join(", ")},<br />
          {a.postcode} {a.city}{zone ? ` · ${t("Zone")} ${zone.id}` : ""}<br />
          <span className="text-brand-700">{whenText}</span>
          {v.note && <><br /><span className="text-stone-500">“{v.note}”</span></>}
        </Block>
      )}
      <PaymentBlock total={totals?.total} weightHold={totals?.weightHold ?? 0} />
      <EInvoiceBlock />
      <ConsentBlock />
    </div>
  );
}

/** Payment method (prototype paymentBlock()): FPX + bank, card (saved / new), e-wallet, cash / card on delivery. */
function PaymentBlock({ total, weightHold }: { total: number | undefined; weightHold: number }) {
  const { t } = useI18n();
  const { control, setValue, register } = useFormContext<CheckoutValues>();
  const fulfil = useWatch({ control, name: "fulfil" });
  const pay = useWatch({ control, name: "payment" });
  const methods = usePaymentMethods(total, fulfil);
  const m = methods.data;
  const free = total != null && total <= 0;

  const opt = (type: CheckoutValues["payment"]["type"], title: string, sub: string, extra: ReactNode, disabled = false) => (
    <div className={cn("rounded-xl border p-3", pay.type === type ? "border-brand-600 bg-brand-50/60" : "border-stone-200", disabled && "opacity-50")}>
      <label className={cn("flex cursor-pointer items-center gap-3", disabled && "cursor-not-allowed")}>
        <input type="radio" name="payType" value={type} checked={pay.type === type} disabled={disabled} onChange={() => setValue("payment.type", type, { shouldDirty: true })} className="size-4 accent-brand-600" />
        <span className="flex-1">
          <span className="block text-sm font-semibold">{title}</span>
          <span className="block text-[11px] text-stone-500">{sub}</span>
        </span>
      </label>
      {pay.type === type && extra && <div className="mt-2 pl-7">{extra}</div>}
    </div>
  );

  // COD no longer allowed (total went up, or Self Pickup): fall back to FPX
  const codBlocked = !!m && pay.type === "cod" && !m.cod.available;
  useEffect(() => {
    if (codBlocked) setValue("payment.type", "fpx");
  }, [codBlocked, setValue]);

  return (
    <div className="border-b border-stone-100 py-4">
      <p className="text-sm font-semibold">{t("Payment method")}</p>
      {free ? (
        <p className="mt-2 rounded-lg bg-brand-50 px-3 py-2 text-xs text-brand-700">{t("Your points and wallet credit cover this order. Nothing more to pay.")}</p>
      ) : !m ? (
        <div className="flex justify-center py-4"><Spinner /></div>
      ) : (
        <div className="mt-2 space-y-2" role="radiogroup" aria-label={t("Payment method")}>
          {opt(
            "fpx",
            t("Online banking (FPX)"),
            t("All Malaysian banks"),
            <select aria-label={t("Bank")} className="input h-9" {...register("payment.bank")}>
              {m.fpxBanks.map((b) => <option key={b}>{b}</option>)}
            </select>,
          )}
          {opt(
            "card",
            t("Credit / debit card"),
            t("Visa, Mastercard, Amex · secured by iPay88"),
            <div className="space-y-1">
              {m.cards.map((c) => (
                <label key={c.id} className="flex items-center gap-2 text-xs">
                  <input type="radio" value={c.id} className="accent-brand-600" {...register("payment.cardId")} />
                  {c.brand} •••• {c.last4} <span className="text-stone-500">{t("exp {d}", { d: c.exp })}</span>
                </label>
              ))}
              <label className="flex items-center gap-2 text-xs">
                <input type="radio" value="new" className="accent-brand-600" {...register("payment.cardId")} />
                {t("New card (entered securely on the iPay88 page)")}
              </label>
            </div>,
          )}
          {opt(
            "ewallet",
            t("E-wallet"),
            m.eWallets.map((w) => w.label).join(" · "),
            <select aria-label={t("E-wallet")} className="input h-9" {...register("payment.wallet")}>
              {m.eWallets.map((w) => <option key={w.id} value={w.id}>{w.label}</option>)}
            </select>,
          )}
          {opt("cod", t("Cash / card on delivery"), m.cod.available ? t("Pay the driver. Orders up to {x}.", { x: formatRM(m.cod.max) }) : t(m.cod.reason ?? "Not available"), null, !m.cod.available)}
        </div>
      )}
      {weightHold > 0 && pay.type !== "cod" && !free && (
        <p className="mt-2 rounded-lg bg-sky-50 px-3 py-2 text-[11px] text-sky-900">
          ⚖️ {t("We'll hold up to {x} extra for items sold by weight. You only pay for the actual weight; the rest is released after packing.", { x: formatRM(weightHold) })}
        </p>
      )}
    </div>
  );
}

function EInvoiceBlock() {
  const { t } = useI18n();
  const { control, register } = useFormContext<CheckoutValues>();
  const on = useWatch({ control, name: "einvoiceOn" });
  return (
    <div className="border-b border-stone-100 py-4">
      <label className="flex items-center gap-2 text-sm font-semibold">
        <input type="checkbox" className="size-4 accent-brand-600" {...register("einvoiceOn")} /> {t("I need an e-Invoice (LHDN)")}
      </label>
      {on ? (
        <>
          <div className="mt-3 grid gap-3 sm:grid-cols-2">
            <TextField name="einvoice.name" label="Name / company" placeholder="As registered" />
            <TextField name="einvoice.tin" label="Tax ID (TIN)" placeholder="e.g. C1234567890" />
            <TextField name="einvoice.idNo" label="MyKad / BRN" placeholder="e.g. 202301012345" />
            <TextField name="einvoice.email" label="E-invoice e-mail" placeholder="accounts@company.com" />
            <TextField name="einvoice.address" label="Billing address" placeholder="Full address" />
            <label className="flex items-center gap-2 self-end pb-2 text-xs">
              <input type="checkbox" className="size-4 accent-brand-600" {...register("einvoice.save")} /> {t("Save for next time")}
            </label>
          </div>
          <p className="field-hint">{t("Issued within 72 hours of delivery and sent to this e-mail.")}</p>
        </>
      ) : (
        <p className="field-hint">{t("For businesses or personal tax claims. Otherwise a consolidated e-Invoice is issued.")}</p>
      )}
    </div>
  );
}

function ConsentBlock() {
  const { t } = useI18n();
  const { register } = useFormContext<CheckoutValues>();
  const err = useFieldError("consent");
  return (
    <div className="space-y-2 py-4 text-xs">
      <label className={cn("flex items-start gap-2", err && "text-rose-700")}>
        <input type="checkbox" className="mt-0.5 size-4 shrink-0 accent-brand-600" aria-invalid={!!err} {...register("consent")} />
        <span>
          {t("I agree to the")} <Link to="/pages/terms" className="text-brand-700 underline">{t("Terms")}</Link>,{" "}
          <Link to="/pages/returns" className="text-brand-700 underline">{t("Refund policy")}</Link> {t("and the processing of my data under the")}{" "}
          <Link to="/pages/privacy" className="text-brand-700 underline">{t("Privacy policy (PDPA)")}</Link>. <span className="text-rose-600">*</span>
        </span>
      </label>
      <label className="flex items-start gap-2">
        <input type="checkbox" className="mt-0.5 size-4 shrink-0 accent-brand-600" {...register("marketing")} />
        <span>{t("Send me offers and new arrivals (optional)")}</span>
      </label>
    </div>
  );
}
