import { Link } from "react-router";
import { Package, Store, Tag } from "lucide-react";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useMarkNotificationsRead } from "../api";
import type { AppNotification } from "../types";
import { formatDayTime } from "./parts";

const ICON = { order: Package, promo: Tag, stock: Store } as const;
export const CHANNEL_LABEL: Record<string, string> = { email: "E-mail", sms: "SMS", whatsapp: "WhatsApp", push: "App / browser" };

/** In-app path for a notification link (the prototype used #/… links). */
const linkOf = (n: AppNotification) => {
  const to = n.link?.replace(/^#/, "");
  return to?.startsWith("/") && !to.startsWith("//") ? to : "/account/notifications";
};

/** One notification (prototype customer-ext.js notifRow): opening it marks it read. */
export function NotificationRow({ n, onOpen }: { n: AppNotification; onOpen?: () => void }) {
  const { t, lang } = useI18n();
  const markRead = useMarkNotificationsRead();
  const Icon = ICON[n.type] ?? Package;
  return (
    <li>
      <Link
        to={linkOf(n)}
        onClick={() => {
          if (!n.read) markRead.mutate({ ids: [n.id] });
          onOpen?.();
        }}
        className={cn("flex gap-3 px-4 py-3 hover:bg-stone-50", !n.read && "bg-brand-50/50")}
      >
        <span className={cn("mt-0.5 flex size-8 shrink-0 items-center justify-center rounded-full", n.read ? "bg-stone-100 text-stone-500" : "bg-brand-600 text-white")} aria-hidden="true">
          <Icon className="size-4" />
        </span>
        <span className="min-w-0 text-xs">
          <span className="block text-sm font-semibold">
            {n.title}
            {!n.read && <span className="sr-only"> ({t("unread")})</span>}
          </span>
          <span className="block text-stone-600">{n.body}</span>
          <span className="mt-0.5 block text-[10px] text-stone-400">
            <time dateTime={n.at}>{formatDayTime(n.at, lang)}</time>
            {n.channels?.length ? ` · ${t("sent by {channels}", { channels: n.channels.map((c) => t(CHANNEL_LABEL[c] ?? c)).join(", ") })}` : ""}
          </span>
        </span>
      </Link>
    </li>
  );
}
