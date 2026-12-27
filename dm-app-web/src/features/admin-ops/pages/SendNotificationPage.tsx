import { useState } from "react";
import { Bell, Mail, MessageCircle, Smartphone } from "lucide-react";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import { ConfirmButton, PageHeader } from "@/components/admin/parts";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useCustomers, useSendNotification } from "../api";
import { SectionCard, useDocumentTitle } from "../components/common";
import { NOTIFICATION_TEMPLATES, fillTemplate, templateFields } from "../logic";
import type { Channel } from "../types";

const CHANNELS: { id: Channel; label: string; icon: typeof Bell }[] = [
  { id: "push", label: "App push", icon: Bell },
  { id: "email", label: "E-mail", icon: Mail },
  { id: "sms", label: "SMS", icon: Smartphone },
  { id: "whatsapp", label: "WhatsApp", icon: MessageCircle },
];

const FIELD_LABEL: Record<string, string> = { orderId: "Order no.", driver: "Driver", title: "Title", text: "Message", product: "Product", amount: "Amount" };

export default function SendNotificationPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Send notification"));
  const send = useSendNotification();
  const [target, setTarget] = useState<"one" | "all">("one");
  const [search, setSearch] = useState("");
  const [userId, setUserId] = useState("");
  const [templateId, setTemplateId] = useState(NOTIFICATION_TEMPLATES[0].id);
  const [channels, setChannels] = useState<Channel[]>(["push"]);
  const [data, setData] = useState<Record<string, string>>({});
  const [progress, setProgress] = useState<{ done: number; failed: number; total: number } | null>(null);
  const [error, setError] = useState<string | null>(null);

  const found = useCustomers({ q: search, pageSize: 8, status: "active" }, target === "one");
  const everyone = useCustomers({ pageSize: 100, status: "active" }, target === "all");
  const template = NOTIFICATION_TEMPLATES.find((x) => x.id === templateId)!;
  const fields = templateFields(templateId);
  const missing = fields.filter((f) => !data[f]?.trim());
  const recipients = target === "all" ? (everyone.data?.items ?? []) : (found.data?.items ?? []).filter((c) => c.id === userId);
  const ready = channels.length > 0 && !missing.length && (target === "all" ? recipients.length > 0 : !!userId);
  const busy = !!progress && progress.done + progress.failed < progress.total;

  const run = async () => {
    setError(null);
    const list = recipients.map((c) => c.id);
    let done = 0;
    let failed = 0;
    let lastError: unknown = null;
    setProgress({ done, failed, total: list.length });
    for (const id of list) {
      try {
        await send.mutateAsync({ userId: id, type: template.type, template: template.id, channels, data: Object.fromEntries(fields.map((f) => [f, data[f].trim()])) });
        done++;
      } catch (e) {
        failed++;
        lastError = e;
      }
      setProgress({ done, failed, total: list.length });
    }
    if (failed) setError(t("{n} message(s) failed: {msg}", { n: failed, msg: errorMessage(lastError) }));
    if (done) toast.success(t("Queued for {n} customer(s).", { n: done }));
  };

  return (
    <div>
      <PageHeader title={t("Send notification")} description={t("Message one customer or everyone through the app, e-mail, SMS or WhatsApp.")} />
      <div className="grid gap-4 lg:grid-cols-[minmax(0,1fr)_22rem]">
        <div className="space-y-4">
          <SectionCard title={t("Who")}>
            <div className="mb-3 grid grid-cols-2 gap-2" role="radiogroup" aria-label={t("Recipients")}>
              {(["one", "all"] as const).map((k) => (
                <label key={k} className={cn("flex cursor-pointer items-center justify-center rounded-lg border py-2 text-sm font-semibold focus-within:ring-2 focus-within:ring-brand-600", target === k ? "border-brand-600 bg-brand-50 text-brand-700" : "border-border")}>
                  <input type="radio" className="sr-only" name="target" checked={target === k} onChange={() => setTarget(k)} />
                  {k === "one" ? t("One customer") : t("All active customers")}
                </label>
              ))}
            </div>
            {target === "one" ? (
              <div className="grid gap-2 sm:grid-cols-2">
                <label className="field">
                  <span className="field-label">{t("Find a customer")}</span>
                  <input className="input" value={search} onChange={(e) => setSearch(e.target.value)} placeholder={t("Name, e-mail or phone")} />
                </label>
                <label className="field">
                  <span className="field-label">{t("Customer")}</span>
                  <select className="input" value={userId} onChange={(e) => setUserId(e.target.value)}>
                    <option value="">{found.isFetching ? t("Searching…") : t("Choose…")}</option>
                    {found.data?.items.map((c) => <option key={c.id} value={c.id}>{c.name} · {c.email}</option>)}
                  </select>
                </label>
              </div>
            ) : (
              <p className="text-sm text-muted-foreground">
                {everyone.isLoading ? t("Counting customers…") : t("{n} active customer(s) will get this message. Marketing messages only reach customers who opted in.", { n: everyone.data?.items.length ?? 0 })}
              </p>
            )}
          </SectionCard>

          <SectionCard title={t("Message")}>
            <label className="field mb-3">
              <span className="field-label">{t("Template")}</span>
              <select className="input" value={templateId} onChange={(e) => setTemplateId(e.target.value)}>
                {NOTIFICATION_TEMPLATES.map((x) => <option key={x.id} value={x.id}>{t(x.label)}</option>)}
              </select>
            </label>
            <div className="grid gap-3 sm:grid-cols-2">
              {fields.map((f) => (
                <label key={f} className={cn("field", f === "text" && "sm:col-span-2")}>
                  <span className="field-label">{t(FIELD_LABEL[f] ?? f)}</span>
                  {f === "text" ? (
                    <textarea className="input" rows={3} maxLength={500} value={data[f] ?? ""} onChange={(e) => setData((d) => ({ ...d, [f]: e.target.value }))} />
                  ) : (
                    <input className="input" maxLength={120} value={data[f] ?? ""} onChange={(e) => setData((d) => ({ ...d, [f]: e.target.value }))} />
                  )}
                </label>
              ))}
            </div>
            <fieldset className="mt-4">
              <legend className="field-label">{t("Channels")}</legend>
              <div className="mt-1 flex flex-wrap gap-2">
                {CHANNELS.map(({ id, label, icon: Icon }) => (
                  <label key={id} className={cn("chip cursor-pointer focus-within:ring-2 focus-within:ring-brand-600", channels.includes(id) && "chip-active")}>
                    <input type="checkbox" className="sr-only" checked={channels.includes(id)} onChange={(e) => setChannels((c) => (e.target.checked ? [...c, id] : c.filter((x) => x !== id)))} />
                    <Icon className="size-4" /> {t(label)}
                  </label>
                ))}
              </div>
            </fieldset>
          </SectionCard>
        </div>

        <aside className="space-y-4">
          <SectionCard title={t("Preview")}>
            <div className="rounded-xl border bg-muted/40 p-3" aria-live="polite">
              <p className="flex items-center gap-2 text-sm font-semibold"><Bell className="size-4 text-brand-600" /> {fillTemplate(template.title, data)}</p>
              <p className="mt-1 text-sm">{fillTemplate(template.body, data)}</p>
              <p className="mt-2 text-[11px] text-muted-foreground">{channels.map((c) => t(CHANNELS.find((x) => x.id === c)!.label)).join(" · ") || t("No channel picked")}</p>
            </div>
            {missing.length > 0 && <p className="mt-2 text-xs text-amber-700">{t("Fill in: {f}", { f: missing.map((f) => t(FIELD_LABEL[f] ?? f)).join(", ") })}</p>}
            {target === "all" ? (
              <ConfirmButton className="btn btn-primary btn-block mt-3" destructive={false} disabled={!ready || busy}
                title={t("Send to {n} customers?", { n: recipients.length })} description={t("This can't be undone.")} confirmLabel={t("Send")} onConfirm={() => void run()}>
                {t("Send to {n} customers", { n: recipients.length })}
              </ConfirmButton>
            ) : (
              <button className="btn btn-primary btn-block mt-3" disabled={!ready || busy} onClick={() => void run()}>{t("Send")}</button>
            )}
            {progress && (
              <p className="mt-2 text-xs text-muted-foreground" role="status">
                {t("{done} of {total} queued", { done: progress.done, total: progress.total })}{progress.failed ? ` · ${t("{n} failed", { n: progress.failed })}` : ""}
              </p>
            )}
            {error && <p className="field-error mt-1" role="alert">{error}</p>}
          </SectionCard>
        </aside>
      </div>
    </div>
  );
}
