import { useEffect } from "react";
import { Controller, useFormContext, useWatch } from "react-hook-form";
import { Check } from "lucide-react";
import { isApiError } from "@/api/errors";
import type { Address } from "@/api/types";
import { ErrorState, Spinner } from "@/components/common/states";
import { DeliveryCalendar, SlotPicker } from "@/features/delivery/components/DeliveryCalendar";
import { useDeliveryQuote, usePickupStores } from "@/features/delivery/api";
import { dayLabel } from "@/features/delivery/calendar";
import { useI18n } from "@/i18n";
import { formatRM, isPostcode } from "@/lib/format";
import { cn } from "@/lib/utils";
import { needsDate, type CheckoutValues } from "../schema";
import { MY_STATES, PlainInput, SectionTitle, useFieldError } from "./Field";

/** Special Delivery handling requests (prototype data.js specialDelivery.handling). */
const HANDLING = [
  { id: "clean", label: "Clean, scale & cut" },
  { id: "ice", label: "Extra ice packs" },
  { id: "call", label: "Call before arrival" },
  { id: "gift", label: "Festive / gift packing" },
];

type Quote = ReturnType<typeof useDeliveryQuote>;

/** Step 1 (prototype views/checkout.js detailsStep()): Delivery or Self Pick Up, address, contact, method, note. */
export function DetailsStep({ addresses, isLoggedIn, postcode }: { addresses: Address[] | undefined; isLoggedIn: boolean; postcode: string }) {
  const { t } = useI18n();
  const { control, setValue } = useFormContext<CheckoutValues>();
  const fulfil = useWatch({ control, name: "fulfil" });
  const quote = useDeliveryQuote(fulfil === "delivery" && isPostcode(postcode) ? postcode : null);
  const defaults = useDeliveryQuote(""); // default fees, before the postcode is known
  const pickupInfo = usePickupStores();
  const pickupOn = (pickupInfo.data?.stores.length ?? 0) > 0;

  // Cheapest delivery option that is switched on (and offered in the zone, once known).
  const methods = (quote.data ?? defaults.data)?.methods.filter((m) => m.group === "delivery") ?? [];
  const fees = methods.map((m) => (m.baseFee !== undefined ? m.baseFee : m.fee)).filter((f): f is number => f != null);
  const fromFee = fees.length ? Math.min(...fees) : 0;

  useEffect(() => {
    if (pickupInfo.data && !pickupOn && fulfil === "pickup") setValue("fulfil", "delivery");
  }, [pickupInfo.data, pickupOn, fulfil, setValue]);

  const toggle = (id: "delivery" | "pickup", label: string, sub: string) => (
    <button
      type="button"
      aria-pressed={fulfil === id}
      onClick={() => setValue("fulfil", id, { shouldDirty: true })}
      className={cn("rounded-xl border px-3 py-2 text-center", fulfil === id ? "border-brand-600 bg-brand-50 ring-1 ring-brand-600" : "border-stone-300 hover:border-brand-600")}
    >
      <span className="block text-sm font-semibold">{label}</span>
      <span className="block text-[11px] text-stone-500">{sub}</span>
    </button>
  );

  return (
    <div>
      <p className="text-sm font-semibold">{t("How would you like to get your order?")}</p>
      <div className={cn("mt-2 grid gap-3", pickupOn ? "grid-cols-2" : "grid-cols-1")}>
        {toggle("delivery", t("Delivery"), t("From {x}", { x: formatRM(fromFee) }))}
        {pickupOn && toggle("pickup", t("Self Pick Up"), t("Free"))}
      </div>

      {fulfil === "delivery" ? (
        <>
          <SectionTitle>{t("Enter your address:")}</SectionTitle>
          <AddressBlock addresses={addresses} isLoggedIn={isLoggedIn} />
          <div className="mt-2" aria-live="polite"><ZoneHint postcode={postcode} quote={quote} /></div>
          <ContactBlock />
          <SectionTitle>{t("Select delivery method:")}</SectionTitle>
          <MethodCards postcode={postcode} quote={quote} />
          <NoteField placeholder="Note (eg: call me, drop at lobby)" label="Note for delivery" />
        </>
      ) : (
        <>
          <PickupBlock info={pickupInfo} />
          <ContactBlock />
          <NoteField placeholder="Note (eg: call me when ready)" label="Note for pick up" />
        </>
      )}
    </div>
  );
}

function NoteField({ placeholder, label }: { placeholder: string; label: string }) {
  const { t } = useI18n();
  const { register } = useFormContext<CheckoutValues>();
  return <textarea rows={2} placeholder={t(placeholder)} aria-label={t(label)} className="input mt-3" {...register("note")} />;
}

function AddressBlock({ addresses, isLoggedIn }: { addresses: Address[] | undefined; isLoggedIn: boolean }) {
  const { t } = useI18n();
  const { control, setValue, register } = useFormContext<CheckoutValues>();
  const addressId = useWatch({ control, name: "addressId" });
  const typed = (
    <div className="mt-2 space-y-2">
      <PlainInput name="address.line1" placeholder="Address" autoComplete="address-line1" />
      <PlainInput name="address.line2" placeholder="Apartment, suite, etc..." autoComplete="address-line2" />
      <PlainInput name="address.postcode" placeholder="Postcode" autoComplete="postal-code" inputMode="numeric" />
      <PlainInput name="address.city" placeholder="City" autoComplete="address-level2" />
      <select aria-label={t("State")} className="input" {...register("address.state")}>
        {MY_STATES.map((s) => <option key={s}>{s}</option>)}
      </select>
      {isLoggedIn && (
        <label className="flex items-center gap-2 text-xs">
          <input type="checkbox" className="size-4 accent-brand-600" {...register("address.saveToBook")} /> {t("Save to address book as preferred")}
        </label>
      )}
    </div>
  );
  if (!addresses?.length) return typed;
  return (
    <div className="mt-2 space-y-2" role="radiogroup" aria-label={t("Saved addresses")}>
      {addresses.map((a) => {
        const on = addressId === a.id;
        return (
          <button
            key={a.id}
            type="button"
            role="radio"
            aria-checked={on}
            onClick={() => setValue("addressId", a.id, { shouldDirty: true })}
            className={cn("flex w-full items-start gap-3 rounded-xl border p-3 text-left", on ? "border-brand-600 bg-brand-50/60" : "border-stone-200 hover:border-brand-600")}
          >
            <span className={cn("mt-0.5 flex size-4 shrink-0 items-center justify-center rounded-full", on ? "bg-brand-600 text-white" : "ring-1 ring-stone-300")}>{on && <Check className="size-3" />}</span>
            <span className="text-xs leading-relaxed">
              <span className="block text-sm font-semibold">
                {a.label}
                {a.preferred && <span className="ml-1 rounded bg-stone-100 px-1.5 text-[9px] font-bold uppercase text-stone-600">{t("Preferred")}</span>}
              </span>
              {[a.line1, a.line2, a.postcode, a.city].filter(Boolean).join(", ")}
              <span className={cn("block", a.zone ? "text-brand-700" : "text-amber-700")}>{a.zone ? `${t("Zone")} ${[a.zone.id, a.zone.name].filter(Boolean).join(" · ")}` : t("Outside delivery area")}</span>
            </span>
          </button>
        );
      })}
      <button
        type="button"
        onClick={() => setValue("addressId", "", { shouldDirty: true })}
        className={cn("w-full rounded-xl border border-dashed p-3 text-sm font-semibold", addressId ? "border-stone-300 text-stone-600" : "border-brand-600 text-brand-700")}
      >
        + {t("Use a new address")}
      </button>
      {!addressId && typed}
    </div>
  );
}

/** Postcode feedback (prototype zoneHint()). */
function ZoneHint({ postcode, quote }: { postcode: string; quote: Quote }) {
  const { t } = useI18n();
  if (!postcode) return <p className="text-xs text-stone-500">{t("We deliver across Kuala Lumpur and the Klang Valley. Enter your postcode to see prices and dates.")}</p>;
  if (!isPostcode(postcode)) return <p className="text-xs text-stone-500">{t("Postcode should be 5 digits.")}</p>;
  if (quote.isError && isApiError(quote.error) && quote.error.reason === "OUT_OF_AREA")
    return (
      <p className="rounded-lg bg-amber-50 px-3 py-2 text-xs text-amber-800">
        {t("We don't deliver to {pc} yet. Choose", { pc: postcode })} <strong>{t("Self Pick Up")}</strong> {t("instead.")}
      </p>
    );
  const z = quote.data?.zone;
  if (!z) return quote.isLoading ? <Spinner className="size-4" /> : null;
  return (
    <p className="rounded-lg bg-brand-50 px-3 py-2 text-xs text-brand-700">
      ✓ {t("We deliver to")} <strong>{postcode}</strong> · {t("Zone")} {z.id}: {z.name}
      {quote.data?.freeOver != null && ` · ${t("free standard delivery over {x}", { x: formatRM(quote.data.freeOver) })}`}
    </p>
  );
}

function ContactBlock() {
  const { t } = useI18n();
  const { register } = useFormContext<CheckoutValues>();
  return (
    <>
      <SectionTitle>{t("Enter your contact info:")}</SectionTitle>
      <div className="mt-2 space-y-2">
        <PlainInput name="contact.fullName" placeholder="Full name" autoComplete="name" />
        <PlainInput name="contact.email" placeholder="Email" type="email" autoComplete="email" />
        <PlainInput name="contact.phone" placeholder="Phone number" type="tel" autoComplete="tel" />
        <label className="flex items-center gap-2 text-xs">
          <input type="checkbox" className="size-4 accent-brand-600" {...register("contact.save")} /> {t("Save this information for faster checkout")}
        </label>
      </div>
    </>
  );
}

/** Delivery options priced for the zone, with the calendar for Scheduled / Special (prototype methodCards()). */
function MethodCards({ postcode, quote }: { postcode: string; quote: Quote }) {
  const { t } = useI18n();
  const { control, setValue, register } = useFormContext<CheckoutValues>();
  const method = useWatch({ control, name: "method" });
  const date = useWatch({ control, name: "date" });
  const slot = useWatch({ control, name: "slot" });
  const methodErr = useFieldError("method");
  const methods = (quote.data?.methods ?? []).filter((m) => m.group === "delivery");

  // keep the chosen method valid for the postcode (e.g. Express isn't offered in zone D)
  useEffect(() => {
    if (!methods.length) return;
    if (!methods.some((m) => m.id === method && m.available)) {
      const first = methods.find((m) => m.available);
      if (first) setValue("method", first.id);
    }
  }, [methods, method, setValue]);

  if (!quote.data?.zone) {
    if (isPostcode(postcode) && quote.isLoading) return <div className="flex justify-center py-6"><Spinner /></div>;
    if (quote.isError && !(isApiError(quote.error) && quote.error.reason === "OUT_OF_AREA")) return <ErrorState error={quote.error} onRetry={() => void quote.refetch()} />;
    return <div className="mt-2"><ZoneHint postcode={postcode} quote={quote} /></div>;
  }

  return (
    <div className="mt-2 space-y-2" role="radiogroup" aria-label={t("Delivery method")}>
      {methods.map((m) => {
        const on = method === m.id && m.available;
        return (
          <div key={m.id} className={cn("rounded-xl border p-3", on ? "border-brand-600 bg-brand-50/60" : m.available ? "border-stone-200" : "border-stone-200 bg-stone-50 opacity-60")}>
            <label className={cn("flex items-center justify-between gap-3", m.available ? "cursor-pointer" : "cursor-not-allowed")}>
              <span className="flex items-center gap-3">
                <input
                  type="radio"
                  name="method"
                  value={m.id}
                  checked={on}
                  disabled={!m.available}
                  onChange={() => setValue("method", m.id, { shouldDirty: true })}
                  className="size-4 accent-brand-600"
                />
                <span>
                  <span className="block text-sm font-semibold">{t(m.label.replace(" Delivery", ""))}</span>
                  <span className={cn("block text-[11px]", m.available ? "text-stone-600" : "text-stone-500")}>{m.note ? t(m.note) : ""}</span>
                </span>
              </span>
              <span className="text-sm font-semibold">{!m.available ? "—" : m.fee === 0 ? t("Free") : formatRM(m.fee)}</span>
            </label>
            {on && needsDate(m.id) && (
              <div className="mt-3 space-y-3">
                <DeliveryCalendar
                  postcode={postcode}
                  method={m.id}
                  value={date || null}
                  onChange={(d) => {
                    if (d !== date) setValue("slot", "");
                    setValue("date", d);
                  }}
                />
                <SlotPicker postcode={postcode} method={m.id} date={date || null} value={slot || null} onChange={(s) => setValue("slot", s)} />
                {m.id === "special" && (
                  <>
                    <fieldset>
                      <legend className="text-xs font-semibold">{t("Handling requests")}</legend>
                      <Controller
                        control={control}
                        name="handling"
                        render={({ field }) => (
                          <div className="mt-1 grid gap-1 sm:grid-cols-2">
                            {HANDLING.map((h) => (
                              <label key={h.id} className="flex items-center gap-2 text-xs">
                                <input
                                  type="checkbox"
                                  className="size-4 accent-brand-600"
                                  checked={field.value.includes(h.id)}
                                  onChange={(e) => field.onChange(e.target.checked ? [...field.value, h.id] : field.value.filter((x) => x !== h.id))}
                                />
                                {t(h.label)}
                              </label>
                            ))}
                          </div>
                        )}
                      />
                    </fieldset>
                    <textarea rows={2} maxLength={200} placeholder={t("Notes for the driver (optional)")} aria-label={t("Notes for the driver")} className="input" {...register("specialNotes")} />
                  </>
                )}
              </div>
            )}
          </div>
        );
      })}
      {methodErr && <p className="sr-only">{t(methodErr)}</p>}
    </div>
  );
}

/** Self Pick Up: store, date (next 7 days) and time (prototype pickupBlock()). */
function PickupBlock({ info }: { info: ReturnType<typeof usePickupStores> }) {
  const { t, lang } = useI18n();
  const { register } = useFormContext<CheckoutValues>();
  const storeErr = useFieldError("pickup.storeId");
  const dateErr = useFieldError("pickup.date");
  const slotErr = useFieldError("pickup.slot");
  if (info.isLoading) return <div className="flex justify-center py-6"><Spinner /></div>;
  if (info.isError || !info.data) return <ErrorState error={info.error} onRetry={() => void info.refetch()} />;
  return (
    <>
      <SectionTitle>{t("Where would you like to pick up?")}</SectionTitle>
      <div className="mt-2 space-y-2" role="radiogroup" aria-label={t("Pick-up store")}>
        {info.data.stores.map((s) => (
          <label key={s.id} className={cn("flex cursor-pointer items-start gap-3 rounded-xl border p-3 has-[:checked]:border-brand-600 has-[:checked]:bg-brand-50/60", storeErr ? "border-rose-300" : "border-stone-200")}>
            <input type="radio" value={s.id} className="mt-1 size-4 accent-brand-600" {...register("pickup.storeId")} />
            <span className="text-xs">
              <span className="block text-sm font-semibold">{s.name}</span>
              {s.address}
              <span className="block text-stone-500">{s.hours}</span>
            </span>
          </label>
        ))}
      </div>
      <div className="mt-3 grid gap-2 sm:grid-cols-2">
        <select aria-label={t("Preferred pick up date")} className={cn("input", dateErr && "input-invalid")} {...register("pickup.date")}>
          <option value="">{t("Preferred pick up date")}</option>
          {info.data.dates.map((d) => <option key={d} value={d}>{dayLabel(d, lang)}</option>)}
        </select>
        <select aria-label={t("Preferred pick up time")} className={cn("input", slotErr && "input-invalid")} {...register("pickup.slot")}>
          <option value="">{t("Preferred time")}</option>
          {info.data.slots.map((s) => <option key={s}>{s}</option>)}
        </select>
      </div>
    </>
  );
}
