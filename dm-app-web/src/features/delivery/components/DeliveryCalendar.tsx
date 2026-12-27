import { useState } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { ErrorState, Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useDeliveryCalendar, useDeliverySlots } from "../api";
import { addMonths, dayLabel, firstWeekday, monthLabel, monthOf, todayIso, WEEKDAYS_SHORT } from "../calendar";
import type { DayState } from "../types";

const DAY_STYLE: Record<DayState | "selected", string> = {
  available: "border-stone-300 bg-white text-stone-900 hover:border-brand-600 hover:bg-brand-50",
  selected: "border-brand-600 bg-brand-600 text-white",
  full: "border-rose-100 bg-rose-50 text-rose-300 line-through",
  holiday: "border-amber-100 bg-amber-50 text-amber-400",
  closed: "border-transparent bg-stone-100 text-stone-300",
  past: "border-transparent bg-stone-50 text-stone-300",
  beyond: "border-transparent bg-stone-50 text-stone-300",
};

/** Month calendar for Scheduled / Special delivery: only bookable days can be picked; others explain why. */
export function DeliveryCalendar({ postcode, method, value, onChange }: { postcode: string; method: string; value: string | null; onChange: (date: string) => void }) {
  const { t, lang } = useI18n();
  const [month, setMonth] = useState(() => (value ? monthOf(value) : monthOf(todayIso())));
  const cal = useDeliveryCalendar(postcode, method, month);
  const data = cal.data;

  if (cal.isError && !data) return <ErrorState error={cal.error} onRetry={() => void cal.refetch()} />;
  const canPrev = !!data && month > data.firstMonth;
  const canNext = !!data && month < data.lastMonth;
  const lead = data?.leadDays ?? 1;
  const zoneDays = data?.zoneDays ?? [];

  return (
    <div className="rounded-xl border border-stone-200 bg-white p-3">
      <div className="flex items-center justify-between">
        <button type="button" onClick={() => setMonth(addMonths(month, -1))} disabled={!canPrev} aria-label={t("Previous month")} className="flex size-8 items-center justify-center rounded-full border border-stone-300 disabled:opacity-30">
          <ChevronLeft className="size-4" />
        </button>
        <p className="flex items-center gap-2 text-sm font-semibold" aria-live="polite">
          {monthLabel(month, lang)} {cal.isFetching && <Spinner className="size-3.5" />}
        </p>
        <button type="button" onClick={() => setMonth(addMonths(month, 1))} disabled={!canNext} aria-label={t("Next month")} className="flex size-8 items-center justify-center rounded-full border border-stone-300 disabled:opacity-30">
          <ChevronRight className="size-4" />
        </button>
      </div>
      <div className="mt-2 grid grid-cols-7 gap-1 text-center text-[11px] font-semibold text-stone-500" aria-hidden="true">
        {WEEKDAYS_SHORT.map((d) => <span key={d}>{t(d)}</span>)}
      </div>
      <div className="mt-1 grid grid-cols-7 gap-1" role="group" aria-label={t("Choose a delivery date")}>
        {Array.from({ length: firstWeekday(month) }, (_, i) => <span key={`b${i}`} aria-hidden="true" />)}
        {(data?.month === month ? data.days : []).map((d) => {
          const day = Number(d.date.slice(8));
          const on = value === d.date;
          if (d.state === "available")
            return (
              <button
                key={d.date}
                type="button"
                onClick={() => onChange(d.date)}
                aria-pressed={on}
                aria-label={`${dayLabel(d.date, lang, true)}, ${t("available")}`}
                className={cn("flex h-9 items-center justify-center rounded-lg border text-sm font-semibold focus-visible:outline-2 focus-visible:outline-brand-600", DAY_STYLE[on ? "selected" : "available"])}
              >
                {day}
              </button>
            );
          return (
            <span key={d.date} title={t(d.reason)} aria-label={`${dayLabel(d.date, lang)}, ${t("unavailable")}: ${t(d.reason)}`} className={cn("flex h-9 items-center justify-center rounded-lg border text-sm", DAY_STYLE[d.state])}>
              {day}
            </span>
          );
        })}
      </div>
      {!data && <div className="flex justify-center py-6"><Spinner /></div>}
      <div className="mt-2 flex flex-wrap gap-x-3 gap-y-1 text-[11px] text-stone-600">
        {(
          [["available", "Available"], ["selected", "Selected"], ["full", "Fully booked"], ["holiday", "Holiday / closed"], ["closed", "No delivery"]] as const
        ).map(([k, l]) => (
          <span key={k} className="flex items-center gap-1.5"><span className={cn("size-3 rounded border", DAY_STYLE[k])} />{t(l)}</span>
        ))}
      </div>
      {data && (
        <p className="mt-1 text-[11px] text-stone-500">
          {data.zone.name}: {zoneDays.length === 7 ? t("every day") : zoneDays.map((d) => t(WEEKDAYS_SHORT[d])).join(", ")} · {t(lead > 1 ? "{n} days notice" : "{n} day notice", { n: lead })} · {t("order before {h}.", { h: `${data.orderCutoffHour % 12} pm` })}
        </p>
      )}
    </div>
  );
}

/** Time windows for the chosen date (fully booked ones are disabled). */
export function SlotPicker({ postcode, method, date, value, onChange }: { postcode: string; method: string; date: string | null; value: string | null; onChange: (slot: string) => void }) {
  const { t, lang } = useI18n();
  const slots = useDeliverySlots(postcode, method, date);
  if (!date) return <p className="text-xs text-stone-500">{t("Pick a date to see time slots.")}</p>;
  if (slots.isLoading) return <div className="flex justify-center py-3"><Spinner /></div>;
  if (slots.isError) return <ErrorState error={slots.error} onRetry={() => void slots.refetch()} />;
  return (
    <fieldset>
      <legend className="text-xs font-semibold">{t(method === "special" ? "2-hour slot on {d}" : "Delivery window on {d}", { d: dayLabel(date, lang) })}</legend>
      <div className="mt-2 grid grid-cols-[repeat(auto-fill,minmax(8rem,1fr))] gap-2">
        {(slots.data ?? []).map((s) => {
          const full = s.state === "full";
          return (
            <label
              key={s.slot}
              className={cn(
                "flex flex-col rounded-lg border px-3 py-2 text-xs has-[:checked]:border-brand-600 has-[:checked]:bg-brand-50 has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-brand-600",
                full ? "cursor-not-allowed border-stone-200 bg-stone-50 text-stone-400" : "cursor-pointer border-stone-300 bg-white",
              )}
            >
              <input type="radio" name={`slot-${method}`} value={s.slot} className="sr-only" checked={value === s.slot && !full} disabled={full} onChange={() => onChange(s.slot)} />
              <span className="font-semibold">{s.slot}</span>
              <span>{full ? t("Fully booked") : t("Available")}</span>
            </label>
          );
        })}
      </div>
    </fieldset>
  );
}
