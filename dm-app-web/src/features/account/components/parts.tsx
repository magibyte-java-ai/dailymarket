import type { ReactNode } from "react";
import { Link } from "react-router";
import { ChevronLeft, ChevronRight } from "lucide-react";
import type { CustomerOrderStatus } from "@/api/types";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { CUSTOMER_STATUS } from "../status";

/**
 * Account page heading (prototype desktopLayout): a back arrow on mobile (sub-pages go to their list, others to
 * My Account) and the page title. `action` sits on the right.
 */
export function AccountHeader({ title, back, action }: { title: string; back?: { to: string; label?: string }; action?: ReactNode }) {
  const { t } = useI18n();
  return (
    <div className="mb-3 flex items-center gap-2">
      <Link to={back?.to ?? "/account"} className="flex size-8 items-center justify-center rounded-full hover:bg-stone-100 md:hidden" aria-label={t("Back")}>
        <ChevronLeft className="size-5" />
      </Link>
      <h1 id="acct-t" className="text-lg font-bold">{t(title)}</h1>
      {action && <div className="ml-auto">{action}</div>}
    </div>
  );
}

/** "← All orders" style link above a sub-page (prototype btn btn-link btn-sm mb-3). */
export function BackLink({ to, children }: { to: string; children: ReactNode }) {
  return (
    <Link to={to} className="btn btn-link btn-sm mb-3">
      <ChevronLeft className="size-4" /> {children}
    </Link>
  );
}

export function OrderStatusChip({ status, className }: { status: CustomerOrderStatus; className?: string }) {
  const { t } = useI18n();
  const s = CUSTOMER_STATUS[status];
  return <span className={cn("rounded-md px-2 py-0.5 text-[10px] font-bold tracking-wide uppercase", s.className, className)}>{t(s.label)}</span>;
}

/** Previous / next pager for 1-based pages. */
export function Pager({ page, pageSize, total, onPage, label }: { page: number; pageSize: number; total: number; onPage: (p: number) => void; label: string }) {
  const { t } = useI18n();
  const pages = Math.max(1, Math.ceil(total / pageSize));
  if (pages <= 1) return null;
  return (
    <nav className="mt-4 flex items-center justify-between gap-2 text-sm" aria-label={label}>
      <button type="button" className="btn btn-outline btn-sm" disabled={page <= 1} onClick={() => onPage(page - 1)}>
        <ChevronLeft className="size-4" /> {t("Previous")}
      </button>
      <span className="text-muted-foreground" aria-live="polite">{t("Page {page} of {pages}", { page, pages })}</span>
      <button type="button" className="btn btn-outline btn-sm" disabled={page >= pages} onClick={() => onPage(page + 1)}>
        {t("Next")} <ChevronRight className="size-4" />
      </button>
    </nav>
  );
}

export const addressText = (a: { line1: string; line2?: string; city: string; postcode: string; state: string }) =>
  [a.line1, a.line2, a.city, a.postcode, a.state, "Malaysia"].filter(Boolean).join(", ");

const TZ = "Asia/Kuala_Lumpur";
const loc = (lang: string) => (lang === "zh" ? "zh-MY" : lang === "ms" ? "ms-MY" : "en-GB");

/** "Tue, 25 Nov" (prototype tracking.js fmtDay). */
export const formatDay = (iso: string, lang = "en") =>
  new Intl.DateTimeFormat(loc(lang), { weekday: "short", day: "numeric", month: "short", timeZone: TZ }).format(new Date(iso));
/** "9:05 am" (prototype tracking.js fmtTime). */
export const formatTime = (iso: string, lang = "en") =>
  new Intl.DateTimeFormat(loc(lang), { hour: "numeric", minute: "2-digit", hour12: true, timeZone: TZ }).format(new Date(iso));
/** "25 Nov, 9:05 am" (prototype customer-ext.js fmtTime, notifications). */
export const formatDayTime = (iso: string, lang = "en") =>
  new Intl.DateTimeFormat(loc(lang), { day: "numeric", month: "short", hour: "numeric", minute: "2-digit", hour12: true, timeZone: TZ }).format(new Date(iso));
