import { useEffect, useState } from "react";
import { toast } from "sonner";
import { ErrorState, LoadingBlock, Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { useMe, useNotifications, useSaveNotificationPrefs } from "../api";
import { CHANNEL_LABEL, NotificationRow } from "../components/NotificationList";
import { AccountHeader, Pager } from "../components/parts";
import { useDocumentTitle } from "../hooks";
import type { NotificationChannel, NotificationPrefs, NotificationType } from "../types";

const TYPES: [NotificationType, string, string][] = [
  ["order", "Order updates", "Confirmed, packed, out for delivery, delivered, refunds"],
  ["promo", "Offers & rewards", "Promotions, points and wallet credit"],
  ["stock", "Back in stock", "Items you asked us to watch"],
];
const CHANNELS: NotificationChannel[] = ["email", "sms", "whatsapp", "push"];

/** Notifications (prototype customer-ext.js notificationsSection): the list, then how we reach you (type × channel). */
export default function NotificationsPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Notifications"));
  const [page, setPage] = useState(1);
  const list = useNotifications({ page });

  let body;
  if (list.isPending) body = <LoadingBlock />;
  else if (list.isError) body = <ErrorState error={list.error} onRetry={() => void list.refetch()} />;
  else if (!list.data.items.length) body = <p className="p-6 text-sm text-stone-500">{t("No notifications yet.")}</p>;
  else
    body = (
      <>
        <ul className="divide-y divide-stone-100">
          {list.data.items.map((n) => <NotificationRow key={n.id} n={n} />)}
        </ul>
        <div className="px-4 pb-4 empty:hidden">
          <Pager page={page} pageSize={list.data.meta.pageSize} total={list.data.meta.total} onPage={setPage} label={t("Notification pages")} />
        </div>
      </>
    );

  return (
    <>
      <AccountHeader title="Notifications" />
      <section className="card overflow-hidden p-0">{body}</section>
      <PrefsForm />
    </>
  );
}

function PrefsForm() {
  const { t } = useI18n();
  const me = useMe();
  const save = useSaveNotificationPrefs();
  const [prefs, setPrefs] = useState<NotificationPrefs | null>(null);
  useEffect(() => {
    if (me.data?.notificationPrefs && !prefs) setPrefs(structuredClone(me.data.notificationPrefs));
  }, [me.data, prefs]);

  if (me.isPending) return <LoadingBlock />;
  if (me.isError) return <ErrorState error={me.error} onRetry={() => void me.refetch()} />;
  if (!prefs) return null;

  const toggle = (type: NotificationType, ch: NotificationChannel) => setPrefs((p) => (p ? { ...p, [type]: { ...p[type], [ch]: !p[type][ch] } } : p));

  return (
    <form
      className="card mt-4"
      aria-labelledby="prefs-title"
      onSubmit={(e) => {
        e.preventDefault();
        save.mutate(prefs, { onSuccess: () => toast.success(t("Notification preferences saved.")) });
      }}
    >
      <h2 id="prefs-title" className="card-title">{t("How should we reach you?")}</h2>
      <p className="card-sub">{t("Order updates for orders in progress are always shown here.")}</p>
      <div className="mt-3 overflow-x-auto">
        <table className="min-w-full text-sm">
          <thead>
            <tr className="text-left text-xs text-stone-500">
              <th scope="col" className="py-2 pr-3 font-semibold">{t("Type")}</th>
              {CHANNELS.map((c) => <th key={c} scope="col" className="px-2 py-2 text-center font-semibold">{t(CHANNEL_LABEL[c])}</th>)}
            </tr>
          </thead>
          <tbody className="divide-y divide-stone-100">
            {TYPES.map(([type, label, desc]) => (
              <tr key={type}>
                <th scope="row" className="py-2 pr-3 text-left font-normal">
                  <span className="font-semibold">{t(label)}</span>
                  <span className="block text-xs text-stone-500">{t(desc)}</span>
                </th>
                {CHANNELS.map((ch) => (
                  <td key={ch} className="px-2 text-center">
                    <input type="checkbox" className="size-4 accent-brand-600" checked={prefs[type][ch]} onChange={() => toggle(type, ch)} aria-label={t("{type} by {channel}", { type: t(label), channel: t(CHANNEL_LABEL[ch]) })} />
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <div className="mt-3 text-right">
        <button className="btn btn-primary" disabled={save.isPending}>
          {save.isPending && <Spinner className="text-white" />} {t("Save preferences")}
        </button>
      </div>
    </form>
  );
}
