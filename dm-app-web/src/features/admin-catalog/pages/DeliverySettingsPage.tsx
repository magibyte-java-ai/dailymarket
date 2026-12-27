import { useState, type ReactNode } from "react";
import { Link } from "react-router";
import { toast } from "sonner";
import { PageHeader } from "@/components/admin/parts";
import { ErrorState, LoadingBlock } from "@/components/common/states";
import { errorMessage, isApiError } from "@/api/errors";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useDeliverySettings, useSaveDeliverySettings } from "../api";
import { RequirePerm, usePageTitle } from "../components/common";
import { DAYS, fmtTime } from "../lib/labels";
import { uniqueId } from "../lib/product";
import type { DeliverySettings, ZoneSetting } from "../types";

// Times every 30 minutes, 6 am – 11 pm.
const TIMES: string[] = [];
for (let m = 6 * 60; m <= 23 * 60; m += 30) TIMES.push(`${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`);
const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
const fmtDay = (d: string, lang: string) =>
  new Intl.DateTimeFormat(lang === "zh" ? "zh-MY" : lang === "ms" ? "ms-MY" : "en-GB", { weekday: "short", day: "numeric", month: "short", year: "numeric", timeZone: "UTC" }).format(new Date(`${d}T00:00:00Z`));
const shortName = (label: string) => label.replace(" Delivery", "");

export default function DeliverySettingsPage() {
  return (
    <RequirePerm perm="settings">
      <DeliveryLoader />
    </RequirePerm>
  );
}

function DeliveryLoader() {
  const { t } = useI18n();
  usePageTitle(t("Delivery"));
  const settings = useDeliverySettings();
  if (settings.isPending) return <LoadingBlock />;
  if (settings.error) return <ErrorState error={settings.error} onRetry={() => void settings.refetch()} />;
  return <DeliveryEditor s={settings.data} />;
}

type Commit = (patch: Partial<DeliverySettings>, message: string, done?: () => void) => void;

function Card({ id, title, sub, children }: { id: string; title: string; sub?: string; children: ReactNode }) {
  return (
    <section id={`dl-${id}`} className="card scroll-mt-24" aria-labelledby={`dl-${id}-t`}>
      <h2 id={`dl-${id}-t`} className="card-title">{title}</h2>
      {sub && <p className="card-sub">{sub}</p>}
      <div className="mt-4">{children}</div>
    </section>
  );
}

/**
 * Admin › Delivery (prototype admin-delivery.js): every section saves on its own straight away, and every change
 * shows on the checkout page at once.
 */
function DeliveryEditor({ s }: { s: DeliverySettings }) {
  const { t } = useI18n();
  const save = useSaveDeliverySettings();
  const fail = (msg: string) => {
    toast.error(msg);
    return false;
  };
  const commit: Commit = (patch, message, done) =>
    save.mutate({ ...s, ...patch }, {
      onSuccess: () => {
        toast.success(message);
        done?.();
      },
      onError: (err) => toast.error(isApiError(err) && Object.keys(err.fields).length ? Object.values(err.fields)[0] : errorMessage(err)),
    });
  const jump: [string, string][] = [["methods", t("Options")], ["scheduled", t("Time slots")], ["zones", t("Zones & pricing")], ["rules", t("Holidays & rules")], ["pickup", t("Self Pickup")]];

  return (
    <div className="space-y-5">
      <PageHeader title={t("Delivery")} />
      <p className="text-sm text-muted-foreground">{t("Everything here shows on the checkout page straight away.")} <Link to="/checkout" className="font-semibold text-brand-700 underline">{t("Open checkout")}</Link></p>
      <nav aria-label={t("Delivery settings sections")} className="no-scrollbar flex gap-2 overflow-x-auto">
        {jump.map(([id, l]) => (
          <a
            key={id}
            href={`#dl-${id}`}
            onClick={(e) => {
              e.preventDefault();
              document.getElementById(`dl-${id}`)?.scrollIntoView({ behavior: "smooth", block: "start" });
            }}
            className="rounded-full border px-3 py-1 text-xs font-semibold whitespace-nowrap hover:border-brand-600 hover:text-brand-700"
          >
            {l}
          </a>
        ))}
      </nav>
      <MethodsCard key={`m${JSON.stringify(s.shipping)}`} s={s} commit={commit} fail={fail} busy={save.isPending} />
      <SlotsCard s={s} commit={commit} fail={fail} />
      <Card id="zones" title={t("Zones & pricing")} sub={t("Leave a price blank if that option is not offered in the zone (e.g. no Express in Zone D).")}>
        <div className="space-y-3">{s.zones.map((z) => <ZoneForm key={`${z.id}${JSON.stringify(z)}`} zone={z} s={s} commit={commit} fail={fail} busy={save.isPending} />)}</div>
      </Card>
      <RulesCard key={`r${s.windowDays}${s.orderCutoffHour}${s.expressCutoffHour}`} s={s} commit={commit} fail={fail} />
      <PickupCard s={s} commit={commit} fail={fail} />
    </div>
  );
}

// ---------------------------------------------------------------- shared bits
function Chips({ items, onRemove, empty }: { items: string[]; onRemove: (i: number) => void; empty?: string }) {
  const { t } = useI18n();
  if (!items.length) return <p className="rounded-xl bg-amber-50 p-3 text-sm text-amber-800">{empty ?? t("Nothing added yet.")}</p>;
  return (
    <ul className="flex flex-wrap gap-2">
      {items.map((x, i) => (
        <li key={`${x}-${i}`} className="flex items-center gap-1 rounded-full border bg-muted/50 py-1 pr-1 pl-3 text-sm">
          {x}
          <button type="button" onClick={() => onRemove(i)} aria-label={t("Remove {x}", { x })} className="flex size-6 items-center justify-center rounded-full text-muted-foreground hover:bg-red-50 hover:text-destructive">✕</button>
        </li>
      ))}
    </ul>
  );
}

const TimeSelect = ({ label, value, onChange }: { label: string; value: string; onChange: (v: string) => void }) => (
  <label className="field">
    <span className="field-label">{label}</span>
    <select className="input" value={value} onChange={(e) => onChange(e.target.value)}>{TIMES.map((x) => <option key={x} value={x}>{fmtTime(x)}</option>)}</select>
  </label>
);

/** "From – to" slot builder shared by scheduled windows, special slots and pick-up times. */
function SlotForm({ list, defaults, withName, onAdd, fail }: { list: string[]; defaults: [string, string]; withName?: boolean; onAdd: (text: string, done: () => void) => void; fail: (m: string) => boolean }) {
  const { t } = useI18n();
  const [name, setName] = useState("");
  const [from, setFrom] = useState(defaults[0]);
  const [to, setTo] = useState(defaults[1]);
  return (
    <form
      className={cn("mt-4 grid items-end gap-2", withName ? "sm:grid-cols-[1.2fr_1fr_1fr_auto]" : "sm:grid-cols-[1fr_1fr_auto]")}
      onSubmit={(e) => {
        e.preventDefault();
        if (to <= from) return fail(t("“To” must be later than “From”."));
        const range = `${fmtTime(from)} – ${fmtTime(to)}`;
        const text = name.trim() ? `${name.trim()} (${range})` : range;
        if (list.some((x) => x.toLowerCase() === text.toLowerCase())) return fail(t("{x} is already in the list.", { x: text }));
        onAdd(text, () => setName(""));
      }}
    >
      {withName && <label className="field"><span className="field-label">{t("Name (optional)")}</span><input className="input" maxLength={20} placeholder="e.g. Evening" value={name} onChange={(e) => setName(e.target.value)} /></label>}
      <TimeSelect label={t("From")} value={from} onChange={setFrom} />
      <TimeSelect label={t("To")} value={to} onChange={setTo} />
      <button className="btn btn-secondary">+ {t("Add")}</button>
    </form>
  );
}

// ---------------------------------------------------------------- sections
function MethodsCard({ s, commit, fail, busy }: { s: DeliverySettings; commit: Commit; fail: (m: string) => boolean; busy: boolean }) {
  const { t } = useI18n();
  const [rows, setRows] = useState(() => s.shipping.map((m) => ({ on: m.enabled !== false, label: m.label, detail: m.detail ?? "", fee: String(m.fee) })));
  const set = (i: number, p: Partial<(typeof rows)[number]>) => setRows((r) => r.map((x, j) => (j === i ? { ...x, ...p } : x)));
  return (
    <Card id="methods" title={t("Delivery options")} sub={t("What shoppers can choose at checkout. Untick to hide an option. The base fee is shown before the shopper enters a postcode; after that, the zone price below is used.")}>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const next = s.shipping.map((m, i) => ({ m, ...rows[i], label: rows[i].label.trim(), detail: rows[i].detail.trim(), fee: m.group === "delivery" ? rows[i].fee.trim() : "0" }));
          if (next.some((x) => !x.label)) return fail(t("Every option needs a name."));
          const badFee = next.find((x) => x.fee === "" || !(Number(x.fee) >= 0));
          if (badFee) return fail(t("{name}: base fee must be 0 or more.", { name: badFee.label }));
          if (!next.some((x) => x.on && x.m.group === "delivery")) return fail(t("Keep at least one delivery option on."));
          commit({ shipping: next.map((x) => ({ ...x.m, enabled: x.on, label: x.label, detail: x.detail, fee: Math.round(Number(x.fee) * 100) / 100 })) }, t("Delivery options saved."));
        }}
      >
        <div className="overflow-x-auto rounded-xl border">
          <table className="w-full min-w-[36rem] text-left text-sm">
            <thead className="bg-muted/60 text-xs text-muted-foreground uppercase">
              <tr><th className="px-3 py-2 font-medium">{t("On")}</th><th className="px-3 py-2 font-medium">{t("Name")}</th><th className="px-3 py-2 font-medium">{t("Description")}</th><th className="px-3 py-2 font-medium">{t("Base fee (RM)")}</th></tr>
            </thead>
            <tbody>
              {s.shipping.map((m, i) => (
                <tr key={m.id} className={cn("border-t", !rows[i].on && "bg-muted/50 text-muted-foreground")}>
                  <td className="px-3 py-2 align-top"><label className="flex items-center gap-2 text-sm font-semibold"><input type="checkbox" className="size-4 accent-brand-600" checked={rows[i].on} onChange={(e) => set(i, { on: e.target.checked })} aria-label={t("{name} on", { name: m.label })} /> {m.icon}</label></td>
                  <td className="px-3 py-2"><input className="input" maxLength={40} value={rows[i].label} onChange={(e) => set(i, { label: e.target.value })} aria-label={t("{name} name", { name: m.label })} /></td>
                  <td className="px-3 py-2"><input className="input" maxLength={120} value={rows[i].detail} onChange={(e) => set(i, { detail: e.target.value })} aria-label={t("{name} description", { name: m.label })} /></td>
                  <td className="px-3 py-2">{m.group !== "delivery" ? <span className="text-sm">{t("Free")}</span> : <input type="number" min="0" step="0.01" className="input w-24 text-right" value={rows[i].fee} onChange={(e) => set(i, { fee: e.target.value })} aria-label={t("{name} base fee (RM)", { name: m.label })} />}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        <div className="mt-3 text-right"><button className="btn btn-primary" disabled={busy}>{t("Save delivery options")}</button></div>
      </form>
    </Card>
  );
}

function SlotsCard({ s, commit, fail }: { s: DeliverySettings; commit: Commit; fail: (m: string) => boolean }) {
  const { t } = useI18n();
  const [handling, setHandling] = useState("");
  const removed = t("Removed.");
  return (
    <Card id="scheduled" title={t("Scheduled & Special delivery slots")} sub={t("Time slots the shopper picks after choosing a date. Fully booked slots are greyed out at checkout.")}>
      <div className="grid gap-6 lg:grid-cols-2">
        <div>
          <p className="text-sm font-semibold">📅 {t("Scheduled Delivery windows")}</p>
          <div className="mt-2"><Chips items={s.scheduledWindows} empty={t("No windows. Scheduled Delivery can't be booked until you add one.")} onRemove={(i) => commit({ scheduledWindows: s.scheduledWindows.filter((_, j) => j !== i) }, removed)} /></div>
          <SlotForm list={s.scheduledWindows} defaults={["17:00", "21:00"]} withName fail={fail} onAdd={(x, done) => commit({ scheduledWindows: [...s.scheduledWindows, x] }, t("{x} added.", { x }), done)} />
        </div>
        <div>
          <p className="text-sm font-semibold">⭐ {t("Special Delivery 2-hour slots")}</p>
          <div className="mt-2"><Chips items={s.special.slots} empty={t("No slots. Special Delivery can't be booked until you add one.")} onRemove={(i) => commit({ special: { ...s.special, slots: s.special.slots.filter((_, j) => j !== i) } }, removed)} /></div>
          <SlotForm list={s.special.slots} defaults={["20:00", "22:00"]} fail={fail} onAdd={(x, done) => commit({ special: { ...s.special, slots: [...s.special.slots, x] } }, t("{x} added.", { x }), done)} />
        </div>
      </div>
      <div className="mt-6 border-t pt-4">
        <p className="text-sm font-semibold">⭐ {t("Special Delivery handling requests")}</p>
        <p className="text-xs text-muted-foreground">{t("Tick-boxes the shopper sees with Special Delivery.")}</p>
        <div className="mt-2"><Chips items={s.special.handling.map((h) => h.label)} onRemove={(i) => commit({ special: { ...s.special, handling: s.special.handling.filter((_, j) => j !== i) } }, removed)} /></div>
        <form
          className="mt-3 flex flex-wrap items-end gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            const text = handling.trim();
            if (!text) return fail(t("Enter a handling request."));
            if (s.special.handling.some((h) => h.label.toLowerCase() === text.toLowerCase())) return fail(t("{x} is already in the list.", { x: text }));
            const id = uniqueId(text, (x) => s.special.handling.some((h) => h.id === x));
            commit({ special: { ...s.special, handling: [...s.special.handling, { id, label: text }] } }, t("{x} added.", { x: text }), () => setHandling(""));
          }}
        >
          <label className="field min-w-48 flex-1"><span className="field-label">{t("New handling request")}</span><input className="input" required maxLength={40} placeholder="e.g. Leave with security guard" value={handling} onChange={(e) => setHandling(e.target.value)} /></label>
          <button className="btn btn-secondary">+ {t("Add")}</button>
        </form>
      </div>
    </Card>
  );
}

function ZoneForm({ zone: z, s, commit, fail, busy }: { zone: ZoneSetting; s: DeliverySettings; commit: Commit; fail: (m: string) => boolean; busy: boolean }) {
  const { t } = useI18n();
  const ids = s.shipping.filter((m) => m.group === "delivery").map((m) => m.id);
  const [fees, setFees] = useState<Record<string, string>>(() => Object.fromEntries(ids.map((id) => [id, z.fees[id] == null ? "" : String(z.fees[id])])));
  const [freeOver, setFreeOver] = useState(z.freeOver == null ? "" : String(z.freeOver));
  const [lead, setLead] = useState(String(z.leadDays));
  const [days, setDays] = useState<number[]>(z.days);
  return (
    <form
      className="rounded-xl border p-4"
      onSubmit={(e) => {
        e.preventDefault();
        const next: Record<string, number | null> = {};
        for (const id of ids) {
          const raw = fees[id].trim();
          if (raw !== "" && !(Number(raw) >= 0)) return fail(t("Zone {id}: prices must be 0 or more.", { id: z.id }));
          next[id] = raw === "" ? null : Math.round(Number(raw) * 100) / 100;
        }
        if (!days.length) return fail(t("Zone {id}: pick at least one delivery day.", { id: z.id }));
        const leadDays = Number(lead);
        if (!(Number.isInteger(leadDays) && leadDays >= 0 && leadDays <= 7)) return fail(t("Zone {id}: days' notice must be 0–7.", { id: z.id }));
        if (freeOver.trim() !== "" && !(Number(freeOver) >= 0)) return fail(t("Zone {id}: free delivery amount must be 0 or more.", { id: z.id }));
        const zone: ZoneSetting = { ...z, fees: { ...z.fees, ...next }, days: [...days].sort(), leadDays, freeOver: freeOver.trim() === "" ? null : Number(freeOver) };
        commit({ zones: s.zones.map((x) => (x.id === z.id ? zone : x)) }, t("Zone {id} saved.", { id: z.id }));
      }}
    >
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <p className="font-semibold">{t("Zone")} {z.id} · {z.name}</p>
        <p className="text-xs text-muted-foreground">{t("Postcodes")} {z.ranges.map(([a, b]) => `${a}–${b}`).join(", ")}</p>
      </div>
      <p className="text-xs text-muted-foreground">{z.areas}</p>
      <div className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        {ids.map((id) => {
          const m = s.shipping.find((x) => x.id === id)!;
          return (
            <label key={id} className="field">
              <span className="field-label">{shortName(m.label)} (RM)</span>
              <input type="number" min="0" step="0.01" placeholder={t("Not offered")} className="input" value={fees[id]} onChange={(e) => setFees((f) => ({ ...f, [id]: e.target.value }))} />
            </label>
          );
        })}
      </div>
      <div className="mt-3 grid gap-3 sm:grid-cols-[1fr_1fr_2fr]">
        <label className="field"><span className="field-label">{t("Free Normal Delivery over (RM)")}</span><input type="number" min="0" step="1" placeholder={t("Never free")} className="input" value={freeOver} onChange={(e) => setFreeOver(e.target.value)} /></label>
        <label className="field"><span className="field-label">{t("Days' notice")}</span><input type="number" min="0" max="7" className="input" value={lead} onChange={(e) => setLead(e.target.value)} /></label>
        <fieldset>
          <legend className="field-label">{t("Delivery days")}</legend>
          <div className="mt-1 flex flex-wrap gap-1">
            {DAYS.map((d, di) => (
              <label key={d} className="cursor-pointer">
                <input type="checkbox" className="peer sr-only" checked={days.includes(di)} onChange={(e) => setDays((x) => (e.target.checked ? [...x, di] : x.filter((y) => y !== di)))} />
                <span className="block rounded-lg border px-2.5 py-1.5 text-xs font-semibold peer-checked:border-brand-600 peer-checked:bg-brand-50 peer-checked:text-brand-700 peer-focus-visible:ring-2 peer-focus-visible:ring-brand-600">{t(d)}</span>
              </label>
            ))}
          </div>
        </fieldset>
      </div>
      <div className="mt-3 text-right"><button className="btn btn-secondary" disabled={busy}>{t("Save zone {id}", { id: z.id })}</button></div>
    </form>
  );
}

function RulesCard({ s, commit, fail }: { s: DeliverySettings; commit: Commit; fail: (m: string) => boolean }) {
  const { t, lang } = useI18n();
  const [windowDays, setWindowDays] = useState(String(s.windowDays));
  const [cut, setCut] = useState(s.orderCutoffHour);
  const [exp, setExp] = useState(s.expressCutoffHour);
  const [date, setDate] = useState("");
  const [reason, setReason] = useState("");
  const [kind, setKind] = useState<"holidays" | "closures">("holidays");
  const offs = [
    ...Object.entries(s.holidays).map(([d, r]) => ({ d, r, k: "holidays" as const })),
    ...Object.entries(s.closures).map(([d, r]) => ({ d, r, k: "closures" as const })),
  ].sort((a, b) => a.d.localeCompare(b.d));
  const without = (d: string) => {
    const holidays = { ...s.holidays };
    const closures = { ...s.closures };
    delete holidays[d];
    delete closures[d];
    return { holidays, closures };
  };
  const hour = (label: string, value: number, onChange: (h: number) => void) => (
    <label className="field">
      <span className="field-label">{label}</span>
      <select className="input" value={value} onChange={(e) => onChange(Number(e.target.value))}>{Array.from({ length: 24 }, (_, h) => <option key={h} value={h}>{fmtTime(`${String(h).padStart(2, "0")}:00`)}</option>)}</select>
    </label>
  );
  return (
    <Card id="rules" title={t("Booking rules, holidays & closures")} sub={t("Dates in this list are greyed out in the checkout calendar for every zone.")}>
      <form
        className="grid items-end gap-3 sm:grid-cols-4"
        onSubmit={(e) => {
          e.preventDefault();
          const n = Number(windowDays);
          if (!(Number.isInteger(n) && n >= 7 && n <= 90)) return fail(t("Book up to must be 7–90 days."));
          commit({ windowDays: n, orderCutoffHour: cut, expressCutoffHour: exp }, t("Booking rules saved."));
        }}
      >
        <label className="field"><span className="field-label">{t("Book up to (days ahead)")}</span><input type="number" min="7" max="90" className="input" value={windowDays} onChange={(e) => setWindowDays(e.target.value)} /></label>
        {hour(t("Next-day cut-off"), cut, setCut)}
        {hour(t("Express cut-off"), exp, setExp)}
        <button className="btn btn-secondary">{t("Save rules")}</button>
      </form>
      <div className="mt-5 border-t pt-4">
        {offs.length ? (
          <ul className="divide-y rounded-xl border">
            {offs.map((o) => (
              <li key={o.d} className="flex items-center justify-between gap-3 px-3 py-2 text-sm">
                <span>
                  <span className="font-semibold">{fmtDay(o.d, lang)}</span> · {o.r}{" "}
                  <span className="ml-1 rounded bg-muted px-1.5 text-[10px] font-bold text-muted-foreground uppercase">{o.k === "holidays" ? t("Holiday") : t("Closure")}</span>
                </span>
                <button type="button" className="text-xs font-semibold text-destructive hover:underline" onClick={() => commit(without(o.d), t("Removed."))}>{t("Remove")}</button>
              </li>
            ))}
          </ul>
        ) : (
          <p className="text-sm text-muted-foreground">{t("No holidays or closures.")}</p>
        )}
        <form
          className="mt-3 grid items-end gap-2 sm:grid-cols-[1fr_2fr_1fr_auto]"
          onSubmit={(e) => {
            e.preventDefault();
            if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return fail(t("Choose a date."));
            if (!reason.trim()) return fail(t("Enter the reason shoppers will see."));
            const next = without(date);
            next[kind][date] = reason.trim();
            commit(next, t("{date} blocked: {reason}.", { date: fmtDay(date, lang), reason: reason.trim() }), () => { setDate(""); setReason(""); });
          }}
        >
          <label className="field"><span className="field-label">{t("Date")}</span><input type="date" required min={iso(new Date())} className="input" value={date} onChange={(e) => setDate(e.target.value)} /></label>
          <label className="field"><span className="field-label">{t("Reason shown to shoppers")}</span><input className="input" required maxLength={60} placeholder="e.g. Hari Raya Aidilfitri" value={reason} onChange={(e) => setReason(e.target.value)} /></label>
          <label className="field"><span className="field-label">{t("Type")}</span><select className="input" value={kind} onChange={(e) => setKind(e.target.value as "holidays" | "closures")}><option value="holidays">{t("Public holiday")}</option><option value="closures">{t("Store closure")}</option></select></label>
          <button className="btn btn-secondary">+ {t("Add date")}</button>
        </form>
      </div>
    </Card>
  );
}

function PickupCard({ s, commit, fail }: { s: DeliverySettings; commit: Commit; fail: (m: string) => boolean }) {
  const { t } = useI18n();
  const [st, setSt] = useState({ name: "", address: "", hours: "Mon – Sun, 10am – 8pm" });
  return (
    <Card id="pickup" title={t("Self Pickup")} sub={t("Stores the shopper can collect from, and the pick-up times they can choose.")}>
      {s.pickupStores.length ? (
        <ul className="grid gap-2 sm:grid-cols-2">
          {s.pickupStores.map((x, i) => (
            <li key={x.id} className="rounded-xl border p-3 text-sm">
              <div className="flex items-start justify-between gap-2">
                <p className="font-semibold">{x.name}</p>
                <button type="button" className="text-xs font-semibold text-destructive hover:underline" onClick={() => commit({ pickupStores: s.pickupStores.filter((_, j) => j !== i) }, t("Removed."))}>{t("Remove")}</button>
              </div>
              <p className="text-xs text-muted-foreground">{x.address}</p>
              <p className="text-xs text-muted-foreground">{x.hours}</p>
            </li>
          ))}
        </ul>
      ) : (
        <p className="rounded-xl bg-amber-50 p-3 text-sm text-amber-800">{t("No stores. Self Pickup is hidden at checkout until you add one.")}</p>
      )}
      <form
        className="mt-3 grid items-end gap-2 sm:grid-cols-[1fr_2fr_1fr_auto]"
        onSubmit={(e) => {
          e.preventDefault();
          const name = st.name.trim();
          const address = st.address.trim();
          if (!name || !address) return fail(t("Store name and address are required."));
          if (s.pickupStores.some((x) => x.name.toLowerCase() === name.toLowerCase())) return fail(t("{x} already exists.", { x: name }));
          const id = uniqueId(name, (x) => s.pickupStores.some((y) => y.id === x));
          commit({ pickupStores: [...s.pickupStores, { id, name, address, hours: st.hours.trim() || "Mon – Sun, 10am – 8pm" }] }, t("{x} added.", { x: name }), () => setSt({ name: "", address: "", hours: "Mon – Sun, 10am – 8pm" }));
        }}
      >
        <label className="field"><span className="field-label">{t("Store name")}</span><input className="input" required maxLength={40} placeholder="e.g. DailyMart Bangsar" value={st.name} onChange={(e) => setSt({ ...st, name: e.target.value })} /></label>
        <label className="field"><span className="field-label">{t("Address")}</span><input className="input" required maxLength={120} value={st.address} onChange={(e) => setSt({ ...st, address: e.target.value })} /></label>
        <label className="field"><span className="field-label">{t("Opening hours")}</span><input className="input" maxLength={40} value={st.hours} onChange={(e) => setSt({ ...st, hours: e.target.value })} /></label>
        <button className="btn btn-secondary">+ {t("Add store")}</button>
      </form>
      <div className="mt-5 border-t pt-4">
        <p className="text-sm font-semibold">{t("Pick-up times")}</p>
        <div className="mt-2"><Chips items={s.pickupSlots} empty={t("No pick-up times. Add at least one.")} onRemove={(i) => commit({ pickupSlots: s.pickupSlots.filter((_, j) => j !== i) }, t("Removed."))} /></div>
        <SlotForm list={s.pickupSlots} defaults={["20:00", "22:00"]} fail={fail} onAdd={(x, done) => commit({ pickupSlots: [...s.pickupSlots, x] }, t("{x} added.", { x }), done)} />
      </div>
    </Card>
  );
}
