import { useState } from "react";
import { Link } from "react-router";
import { Bell } from "lucide-react";
import { DropdownMenu, DropdownMenuContent, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { useI18n } from "@/i18n";
import { useMarkNotificationsRead, useNotifications } from "../api";
import { NotificationRow } from "./NotificationList";
import "../i18n";

/**
 * Header bell for logged-in customers (prototype app.js bell + customer-ext.js bellPanel): unread count; opens a
 * panel with the latest 8 notifications, "Mark all read" and "See all & settings". Opening one marks it read.
 */
export function NotificationsBell() {
  const { t } = useI18n();
  const [open, setOpen] = useState(false);
  const { data } = useNotifications({ page: 1 });
  const markRead = useMarkNotificationsRead();
  const unread = data?.unread ?? 0;
  const list = (data?.items ?? []).slice(0, 8);
  return (
    <DropdownMenu open={open} onOpenChange={setOpen}>
      <DropdownMenuTrigger
        className="relative flex size-10 items-center justify-center rounded-full text-stone-700 hover:bg-stone-100"
        aria-label={t("Notifications, {n} unread", { n: unread })}
      >
        <Bell className="size-5" strokeWidth={1.7} />
        {unread > 0 && (
          <span className="absolute right-1 top-1 flex h-4 min-w-4 items-center justify-center rounded-full bg-deal px-1 text-[10px] font-bold text-white" aria-hidden="true">
            {unread}
          </span>
        )}
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end" className="w-80 max-w-[calc(100vw-1rem)] rounded-xl p-0">
        <div className="flex items-center justify-between border-b border-stone-100 px-4 py-3">
          <p className="font-bold">{t("Notifications")}</p>
          {unread > 0 && (
            <button type="button" className="btn btn-link btn-sm" onClick={() => markRead.mutate({ all: true })} disabled={markRead.isPending}>
              {t("Mark all read")}
            </button>
          )}
        </div>
        {list.length ? (
          <ul className="max-h-96 divide-y divide-stone-100 overflow-y-auto">
            {list.map((n) => <NotificationRow key={n.id} n={n} onOpen={() => setOpen(false)} />)}
          </ul>
        ) : (
          <p className="px-4 py-8 text-center text-sm text-stone-500">{t("No notifications yet.")}</p>
        )}
        <Link
          to="/account/notifications"
          onClick={() => setOpen(false)}
          className="block border-t border-stone-100 py-2.5 text-center text-xs font-semibold text-brand-700 hover:underline"
        >
          {t("See all & settings")}
        </Link>
      </DropdownMenuContent>
    </DropdownMenu>
  );
}
