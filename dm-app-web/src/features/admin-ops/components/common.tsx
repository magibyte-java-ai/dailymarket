import { useEffect, type ReactNode } from "react";
import { Link } from "react-router";
import { ChevronLeft } from "lucide-react";
import type { OrderPayment, OrderStatus } from "@/api/types";
import { ORDER_STATUS_TONE, StatusBadge, type Tone } from "@/components/admin/parts";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { ORDER_STATUS_LABEL } from "../logic";
import { ActingBar } from "./ActingBar";

/** Sets "<title> | DailyMarket Admin". */
export function useDocumentTitle(title: string) {
  useEffect(() => {
    document.title = `${title} | DailyMarket Admin`;
  }, [title]);
}

export function OrderStatusBadge({ status }: { status: OrderStatus }) {
  const { t } = useI18n();
  return <StatusBadge tone={ORDER_STATUS_TONE[status]}>{t(ORDER_STATUS_LABEL[status])}</StatusBadge>;
}

export const PAYMENT_STATUS: Record<OrderPayment["status"], [string, Tone]> = {
  unpaid: ["Unpaid", "amber"],
  pending: ["Pending", "amber"],
  paid: ["Paid", "green"],
  cod_due: ["COD due", "blue"],
  failed: ["Failed", "red"],
  refunded: ["Refunded", "gray"],
  partially_refunded: ["Part refunded", "orange"],
};

export function PaymentBadge({ status }: { status: OrderPayment["status"] }) {
  const { t } = useI18n();
  const [label, tone] = PAYMENT_STATUS[status] ?? [status, "gray"];
  return <StatusBadge tone={tone}>{t(label)}</StatusBadge>;
}

export const PAYMENT_TYPE_LABEL: Record<string, string> = { fpx: "FPX", card: "Card", ewallet: "e-wallet", cod: "COD" };

/** Delivery options as the prototype names them (DM.data.shipping). */
export const DELIVERY_METHOD_LABEL: Record<string, string> = {
  standard: "Normal Delivery", express: "Express Delivery", scheduled: "Scheduled Delivery", special: "Special Delivery", pickup: "Self Pickup",
};

/** Ops-board colours per stage (prototype shells.js STAGE_STYLE): tile tone, icon and the table's dot. */
export const STAGE_STYLE: Record<OrderStatus, { icon: string; tone: string; dot: string }> = {
  ordered: { icon: "🧾", tone: "border-sky-200 bg-sky-50 text-sky-800", dot: "bg-sky-500" },
  confirmed: { icon: "✔️", tone: "border-indigo-200 bg-indigo-50 text-indigo-800", dot: "bg-indigo-500" },
  packed: { icon: "📦", tone: "border-violet-200 bg-violet-50 text-violet-800", dot: "bg-violet-500" },
  canceled: { icon: "✖️", tone: "border-rose-200 bg-rose-50 text-rose-800", dot: "bg-rose-500" },
  in_transit: { icon: "🚚", tone: "border-amber-200 bg-amber-50 text-amber-800", dot: "bg-amber-500" },
  delivered: { icon: "📬", tone: "border-emerald-200 bg-emerald-50 text-emerald-800", dot: "bg-emerald-500" },
};

/** "● Packed": the stage with its coloured dot, like the prototype's orders table. */
export function StageLabel({ status }: { status: OrderStatus }) {
  const { t } = useI18n();
  return (
    <span className="inline-flex items-center gap-1.5 whitespace-nowrap">
      <span className={cn("size-2 rounded-full", STAGE_STYLE[status].dot)} aria-hidden="true" />
      {t(ORDER_STATUS_LABEL[status])}
    </span>
  );
}

/**
 * Admin page title, in the prototype shell's order (shells.js): "Admin & vendor console", the h1, then the
 * "Signed in as … / Find" strip. Pages with summary figures (Dashboard, Orders) pass actingBar={false} and render
 * <ActingBar /> after their <AdminKpis />.
 */
export function AdminTitle({ children, actingBar = true }: { children: ReactNode; actingBar?: boolean }) {
  const { t } = useI18n();
  return (
    <>
      <div>
        <p className="text-sm text-stone-500 print:hidden">{t("Admin & vendor console")}</p>
        <h1 className="text-3xl font-bold">{children}</h1>
      </div>
      {actingBar && <ActingBar />}
    </>
  );
}

export function SectionCard({ title, actions, children, className }: { title: ReactNode; actions?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={cn("card", className)}>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <h2 className="card-title">{title}</h2>
        {actions}
      </div>
      {children}
    </section>
  );
}

export function BackLink({ to, children }: { to: string; children: ReactNode }) {
  return (
    <Link to={to} className="btn btn-link btn-sm mb-2 -ml-2 inline-flex items-center gap-1">
      <ChevronLeft className="size-4" /> {children}
    </Link>
  );
}

/** Field error under an input (react-hook-form or server `fields`). */
export function FieldError({ id, message }: { id?: string; message?: string | null }) {
  if (!message) return null;
  return <p id={id} className="field-error" role="alert">{message}</p>;
}
