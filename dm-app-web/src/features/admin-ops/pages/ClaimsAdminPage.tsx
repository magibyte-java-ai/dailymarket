import { useState, type FormEvent } from "react";
import { Link } from "react-router";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import { useAuth } from "@/auth/AuthProvider";
import { useListParams } from "@/components/admin/useListParams";
import { EmptyState, ErrorState, LoadingBlock } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatDateTime, formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useClaims, useResolveClaim } from "../api";
import { AdminTitle, useDocumentTitle } from "../components/common";
import { Guard } from "../components/Guard";
import type { AdminClaim, ResolveClaimBody } from "../types";

const TABS: [string, string][] = [["open", "Open"], ["approved", "Approved"], ["rejected", "Rejected"], ["all", "All"]];
const WANTS: Record<AdminClaim["resolution"], string> = { wallet: "wallet credit", original: "refund", replace: "replacement" };

/** "Problem reports" (prototype admin-ops.js claims): Open / Approved / Rejected / All, approve with a refund or reject. */
export default function ClaimsAdminPage() {
  const { t } = useI18n();
  useDocumentTitle(t("Problem reports"));
  return (
    <div className="space-y-6">
      <AdminTitle>{t("Problem reports")}</AdminTitle>
      <Guard perm="orders">
        <Claims />
      </Guard>
    </div>
  );
}

function Claims() {
  const { t } = useI18n();
  const list = useListParams({ pageSize: 20 });
  const show = list.get("show") || "open";
  const claims = useClaims({ page: list.page, pageSize: list.pageSize, status: show });
  const counts = (claims.data?.meta as { counts?: Record<string, number> } | undefined)?.counts;
  const meta = claims.data?.meta;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap gap-2">
        {TABS.map(([k, l]) => (
          <Link key={k} to={`/admin/claims?show=${k}`} aria-current={show === k ? "page" : undefined}
            className={cn("rounded-full border px-3 py-1 text-xs font-semibold", show === k ? "border-brand-600 bg-brand-50 text-brand-700" : "border-stone-300 text-stone-700")}>
            {t(l)} ({counts?.[k] ?? 0})
          </Link>
        ))}
      </div>
      {claims.isLoading ? <LoadingBlock /> : claims.error && !claims.data ? (
        <div className="card"><ErrorState error={claims.error} onRetry={() => void claims.refetch()} /></div>
      ) : !claims.data?.items.length ? (
        <EmptyState title={t("No reports here")} text={t("Customers report problems from their order page within 3 days of delivery.")} />
      ) : (
        <>
          <ul className="card divide-y divide-stone-100 p-0">
            {claims.data.items.map((c) => <ClaimRow key={`${c.id}-${c.status}`} claim={c} />)}
          </ul>
          {meta && meta.total > meta.pageSize && (
            <div className="flex items-center justify-end gap-2 text-xs text-stone-500">
              <button className="btn btn-outline btn-sm" disabled={meta.page <= 1} onClick={() => list.setPage(meta.page - 1)}>{t("Previous")}</button>
              <span>{t("Page {p} of {n}", { p: meta.page, n: Math.ceil(meta.total / meta.pageSize) })}</span>
              <button className="btn btn-outline btn-sm" disabled={meta.page * meta.pageSize >= meta.total} onClick={() => list.setPage(meta.page + 1)}>{t("Next")}</button>
            </div>
          )}
        </>
      )}
    </div>
  );
}

function ClaimRow({ claim: c }: { claim: AdminClaim }) {
  const { t, lang } = useI18n();
  const { can } = useAuth();
  const resolve = useResolveClaim();
  const [amount, setAmount] = useState(String(c.amount));
  const [to, setTo] = useState<"wallet" | "original">(c.resolution === "wallet" ? "wallet" : "original");
  const [note, setNote] = useState("");

  const submit = (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    // which button submitted: Approve or Reject (Enter in a field approves, like the prototype)
    const submitter = (e.nativeEvent as SubmitEvent).submitter as HTMLButtonElement | null;
    const decision: ResolveClaimBody["decision"] = submitter?.value === "rejected" ? "rejected" : "approved";
    resolve.mutate(
      { id: c.id, decision, amount: decision === "approved" ? Number(amount) || c.amount : undefined, to: decision === "approved" ? to : undefined, note: note.trim() || undefined },
      {
        onSuccess: (r) => toast.success(r.status === "approved" ? t("Approved: {rm} refunded.", { rm: formatRM(r.refundAmount) }) : t("Report rejected.")),
        onError: (err) => toast.error(errorMessage(err)),
      },
    );
  };

  const to_ = c.refundTo ?? (c.resolution === "original" ? "original" : "wallet");
  return (
    <li className="p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 text-sm">
          <p className="font-semibold">
            {c.id} · <Link to={`/admin/orders/${encodeURIComponent(c.orderId)}`} className="text-brand-700 underline">{c.orderId}</Link> · {c.customer}
          </p>
          <p className="text-xs text-stone-500">{formatDateTime(c.createdAt, lang)} · {t("wants")}: {t(WANTS[c.resolution])}</p>
          <ul className="mt-1 text-xs">
            {c.items.map((it, i) => (
              <li key={i}>• {it.name ?? t("Item")} × {it.qty}: <strong>{it.reason}</strong></li>
            ))}
          </ul>
          {c.note && <p className="mt-1 text-xs text-stone-700">“{c.note}”</p>}
          {c.photos.length > 0 && (
            <div className="mt-2 flex gap-2">
              {c.photos.map((p, i) => (
                <span key={i} className="size-14 overflow-hidden rounded border border-stone-200">
                  <img src={p} alt={t("Photo {n}", { n: i + 1 })} className="size-full object-cover" loading="lazy" />
                </span>
              ))}
            </div>
          )}
          {c.status !== "open" && (
            <p className={cn("mt-1 text-xs font-semibold", c.status === "approved" ? "text-emerald-700" : "text-rose-600")}>
              {c.status === "approved" ? t("Approved · {rm} to {to}", { rm: formatRM(c.refundAmount ?? 0), to: to_ }) : t("Rejected")}
              {c.reply ? ` · “${c.reply}”` : ""}
            </p>
          )}
        </div>
        {c.status === "open" && can("orders") && (
          <form onSubmit={submit} className="grid w-full gap-2 sm:w-72">
            <div className="grid grid-cols-2 gap-2">
              <input className="input h-9" type="number" step="0.01" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} aria-label={t("Refund amount")} />
              <select className="input h-9" value={to} onChange={(e) => setTo(e.target.value as "wallet" | "original")} aria-label={t("Refund to")}>
                <option value="wallet">{t("Wallet")}</option>
                <option value="original">{t("Original payment")}</option>
              </select>
            </div>
            <input className="input h-9" value={note} maxLength={2000} onChange={(e) => setNote(e.target.value)} placeholder={t("Message to customer")} aria-label={t("Message to customer")} />
            <div className="flex gap-2">
              <button name="decision" value="approved" className="btn btn-primary btn-sm flex-1" disabled={resolve.isPending}>{t("Approve")}</button>
              <button name="decision" value="rejected" className="btn btn-outline btn-sm flex-1" disabled={resolve.isPending}>{t("Reject")}</button>
            </div>
          </form>
        )}
      </div>
    </li>
  );
}
