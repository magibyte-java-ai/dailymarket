import type { ReactNode } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Link, useSearchParams } from "react-router";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import type { Promo } from "@/api/types";
import { EmptyState, ErrorState, LoadingBlock, Spinner } from "@/components/common/states";
import { Skeleton } from "@/components/ui/skeleton";
import { useApplyPromo } from "@/features/cart/api";
import { useI18n } from "@/i18n";
import { formatDate, formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useInviteFriend, useMyPromos, usePoints, useRedeemReferral, useReferral, useWallet } from "../api";
import { AccountHeader } from "../components/parts";
import { useDocumentTitle } from "../hooks";
import { inviteSchema, referralCodeSchema } from "../schemas";
import type { Referral } from "../types";

const TABS = [
  ["points", "Points"],
  ["wallet", "Wallet"],
  ["referral", "Refer a friend"],
  ["promos", "Promo codes"],
] as const;
type Tab = (typeof TABS)[number][0];

/** My Rewards (prototype customer-ext.js rewardsTabs): points, wallet, refer a friend and promo codes (?tab=). */
export default function RewardsPage() {
  const { t } = useI18n();
  useDocumentTitle(t("My Rewards"));
  const [params] = useSearchParams();
  const raw = params.get("tab");
  const tab: Tab = TABS.find(([id]) => id === raw)?.[0] ?? "points";
  const points = usePoints();
  const wallet = useWallet();
  const referral = useReferral();

  return (
    <>
      <AccountHeader title="My Rewards" />
      <div className="grid gap-3 sm:grid-cols-3">
        <Tile to="?tab=points" label={t("Points")} loading={points.isPending}
          value={points.data ? points.data.balance.toLocaleString() : "–"} sub={points.data ? t("= {amount} off", { amount: formatRM(points.data.valueRM) }) : ""} />
        <Tile to="?tab=wallet" label={t("Wallet (store credit)")} loading={wallet.isPending} value={wallet.data ? formatRM(wallet.data.balance) : "–"} sub={t("Use at checkout")} />
        <Tile to="?tab=referral" label={t("Refer a friend")} loading={referral.isPending} value={referral.data ? formatRM(referral.data.reward) : "–"} sub={t("for you and your friend")} />
      </div>
      <nav className="no-scrollbar mt-5 flex gap-5 overflow-x-auto border-b border-stone-100" aria-label={t("Rewards")}>
        {TABS.map(([id, label]) => (
          <Link
            key={id}
            to={`?tab=${id}`}
            aria-current={tab === id ? "page" : undefined}
            className={cn("whitespace-nowrap border-b-2 px-1 pb-2 text-sm", tab === id ? "border-brand-600 font-bold text-brand-700" : "border-transparent text-stone-600 hover:text-stone-900")}
          >
            {t(label)}
          </Link>
        ))}
      </nav>
      <div className="mt-4">
        {tab === "points" ? <PointsTab /> : tab === "wallet" ? <WalletTab /> : tab === "referral" ? <ReferralTab /> : <PromosTab />}
      </div>
    </>
  );
}

function Tile({ to, label, value, sub, loading }: { to: string; label: string; value: string; sub: string; loading: boolean }) {
  return (
    <Link to={to} className="card block p-4 hover:ring-2 hover:ring-brand-100">
      <p className="text-xs text-stone-500">{label}</p>
      {loading ? <Skeleton className="my-1 h-7 w-24" /> : <p className="text-2xl font-bold">{value}</p>}
      <p className="text-xs text-stone-500">{sub}</p>
    </Link>
  );
}

function Txns<T>({ rows, render }: { rows: T[]; render: (row: T) => ReactNode }) {
  const { t } = useI18n();
  if (!rows.length) return <p className="py-4 text-sm text-stone-500">{t("Nothing yet.")}</p>;
  return <ul className="divide-y divide-stone-100">{rows.map(render)}</ul>;
}

function PointsTab() {
  const { t, lang } = useI18n();
  const { data, isPending, isError, error, refetch } = usePoints();
  if (isPending) return <LoadingBlock />;
  if (isError) return <ErrorState error={error} onRetry={() => void refetch()} />;
  const r = data.rules;
  return (
    <>
      <div className="card">
        <h2 className="card-title">{t("How points work")}</h2>
        <ul className="mt-2 list-disc space-y-1 pl-5 text-sm text-stone-700">
          <li>
            {t("Earn")} <strong>{t("{n} point for every RM1", { n: r.earnPerRM })}</strong> {t("you pay. Points are added when your order is delivered.")}
          </li>
          <li>
            <strong>{t("{n} points = RM1", { n: r.redeemPointsPerRM })}</strong> {t("off. Use from {min} points, up to {pct}% of your items. Tick “Use points” at checkout.", { min: r.minRedeem, pct: Math.round(r.maxShareOfItems * 100) })}
          </li>
          <li>{t("Points from canceled orders are returned.")}</li>
        </ul>
      </div>
      <div className="card mt-4">
        <h2 className="card-title">{t("Points history")}</h2>
        <Txns
          rows={data.txns}
          render={(x) => (
            <li key={x.id} className="flex justify-between gap-3 py-2 text-sm">
              <span>
                {x.note}
                <span className="block text-xs text-stone-500">{formatDate(x.at, lang)}{x.status === "pending" ? ` · ${t("pending")}` : ""}</span>
              </span>
              <span className={cn("font-semibold", x.points < 0 ? "text-rose-600" : "text-emerald-700")}>{x.points > 0 ? "+" : ""}{x.points}</span>
            </li>
          )}
        />
      </div>
    </>
  );
}

function WalletTab() {
  const { t, lang } = useI18n();
  const { data, isPending, isError, error, refetch } = useWallet();
  if (isPending) return <LoadingBlock />;
  if (isError) return <ErrorState error={error} onRetry={() => void refetch()} />;
  return (
    <>
      <div className="card">
        <h2 className="card-title">{t("Your wallet")}</h2>
        <p className="mt-1 text-sm text-stone-600">
          {t("Store credit from refunds, referrals and goodwill. It's used automatically if you tick “Use wallet” at checkout. No expiry, no cash value.")}
        </p>
      </div>
      <div className="card mt-4">
        <h2 className="card-title">{t("Wallet history")}</h2>
        <Txns
          rows={data.txns}
          render={(x) => (
            <li key={x.id} className="flex justify-between gap-3 py-2 text-sm">
              <span>
                {x.note}
                <span className="block text-xs text-stone-500">{formatDate(x.at, lang)} · {t(x.type)}</span>
              </span>
              <span className={cn("font-semibold", x.amount < 0 ? "text-rose-600" : "text-emerald-700")}>{x.amount > 0 ? "+" : "−"}{formatRM(Math.abs(x.amount))}</span>
            </li>
          )}
        />
      </div>
    </>
  );
}

function ReferralTab() {
  const { t, lang } = useI18n();
  const { data: ref, isPending, isError, error, refetch } = useReferral();
  if (isPending) return <LoadingBlock />;
  if (isError) return <ErrorState error={error} onRetry={() => void refetch()} />;
  const reward = formatRM(ref.reward);
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(ref.code);
      toast.success(t("Copied."));
    } catch {
      toast(ref.code);
    }
  };
  return (
    <>
      <div className="card">
        <h2 className="card-title">{t("Give {a}, get {a}", { a: reward })}</h2>
        <p className="mt-1 text-sm text-stone-600">
          {t("Share your code. Your friend gets {a} wallet credit for their first order over {min}, and you get {a} when it's delivered.", { a: reward, min: formatRM(ref.minOrder) })}
        </p>
        <div className="mt-3 flex flex-wrap items-center gap-2">
          <span className="rounded-lg border-2 border-dashed border-brand-600 px-4 py-2 font-mono text-lg font-bold tracking-wider text-brand-700">{ref.code}</span>
          <button type="button" className="btn btn-outline btn-sm" onClick={() => void copy()}>{t("Copy code")}</button>
          <a
            href={`https://wa.me/?text=${encodeURIComponent(`Get ${reward} off fresh seafood at DailyMarket with my code ${ref.code}`)}`}
            target="_blank" rel="noopener noreferrer" className="btn btn-secondary btn-sm"
          >
            {t("Share on WhatsApp")}
          </a>
        </div>
        <InviteForm />
      </div>
      <div className="card mt-4">
        <h2 className="card-title">{t("Your invites")}</h2>
        <Txns
          rows={ref.invites}
          render={(x) => (
            <li key={`${x.name}-${x.at}`} className="flex justify-between gap-3 py-2 text-sm">
              <span>
                {x.name}
                <span className="block text-xs text-stone-500">{formatDate(x.at, lang)}</span>
              </span>
              <span className={cn("text-xs font-semibold", x.status === "completed" ? "text-emerald-700" : "text-stone-500")}>
                {x.status === "completed" ? t("+{amount} earned", { amount: formatRM(x.reward) }) : x.status === "joined" ? t("Joined · waiting for first order") : t("Invited")}
              </span>
            </li>
          )}
        />
      </div>
      <div className="card mt-4"><RedeemForm referral={ref} /></div>
    </>
  );
}

function InviteForm() {
  const { t } = useI18n();
  const invite = useInviteFriend();
  const { register, handleSubmit, setError, reset, formState: { errors } } = useForm<{ to: string }>({ resolver: zodResolver(inviteSchema), defaultValues: { to: "" } });
  const submit = handleSubmit(({ to }) =>
    invite.mutate(to, {
      onSuccess: () => {
        toast.success(t("Invite sent to {to}.", { to }));
        reset();
      },
      onError: (e) => setError("to", { message: isApiError(e) && e.fields.to ? e.fields.to : errorMessage(e) }),
    }),
  );
  return (
    <form onSubmit={submit} noValidate className="mt-4 grid items-start gap-4 sm:grid-cols-[1fr_auto]">
      <label className="field">
        <span className="field-label">{t("Invite by e-mail or phone")}</span>
        <input className={cn("input", errors.to && "input-invalid")} placeholder="friend@example.com" aria-invalid={!!errors.to} {...register("to")} />
        {errors.to && <span className="field-error" role="alert">{t(errors.to.message ?? "")}</span>}
      </label>
      <div className="field">
        <span className="field-label" aria-hidden="true">&nbsp;</span>
        <button className="btn btn-primary" disabled={invite.isPending}>
          {invite.isPending && <Spinner className="text-white" />} {t("Send invite")}
        </button>
      </div>
    </form>
  );
}

function RedeemForm({ referral }: { referral: Referral }) {
  const { t } = useI18n();
  const redeem = useRedeemReferral();
  const { register, handleSubmit, setError, formState: { errors } } = useForm<{ code: string }>({ resolver: zodResolver(referralCodeSchema), defaultValues: { code: "" } });
  if (referral.redeemed)
    return <p className="text-sm">{t("You joined with code")} <strong>{referral.redeemed.code}</strong>.</p>;
  const submit = handleSubmit(({ code }) =>
    redeem.mutate(code, {
      onSuccess: (r) => toast.success(r.message),
      onError: (e) => setError("code", { message: isApiError(e) && e.fields.code ? e.fields.code : errorMessage(e) }),
    }),
  );
  return (
    <form onSubmit={submit} noValidate className="grid items-start gap-4 sm:grid-cols-[1fr_auto]">
      <label className="field">
        <span className="field-label">{t("Have a friend's code?")}</span>
        <input className={cn("input font-mono uppercase", errors.code && "input-invalid")} placeholder="e.g. AINA10" aria-invalid={!!errors.code} {...register("code")} />
        {errors.code && <span className="field-error" role="alert">{t(errors.code.message ?? "")}</span>}
      </label>
      <div className="field">
        <span className="field-label" aria-hidden="true">&nbsp;</span>
        <button className="btn btn-secondary" disabled={redeem.isPending}>
          {redeem.isPending && <Spinner />} {t("Redeem")}
        </button>
      </div>
    </form>
  );
}

/* ---------------- promo codes (prototype account.js rewardsSection) ---------------- */

type Show = "" | "active" | "used-up" | "expired";
const SHOW_STATE: Record<Exclude<Show, "">, Promo["state"]> = { active: "active", "used-up": "used", expired: "expired" };
const PROMO_BADGE: Record<Promo["state"], [string, string]> = {
  active: ["Active", "bg-emerald-100 text-emerald-800"],
  used: ["Fully used", "bg-stone-200 text-stone-700"],
  expired: ["Expired", "bg-rose-100 text-rose-800"],
  upcoming: ["Upcoming", "bg-sky-100 text-sky-800"],
};
const ORDER: Record<Promo["state"], number> = { active: 0, upcoming: 1, used: 2, expired: 3 };

function PromosTab() {
  const { t } = useI18n();
  const [params] = useSearchParams();
  const raw = params.get("show");
  const show: Show = raw === "active" || raw === "used-up" || raw === "expired" ? raw : "";
  const { data, isPending, isError, error, refetch } = useMyPromos();
  if (isPending) return <LoadingBlock />;
  if (isError) return <ErrorState error={error} onRetry={() => void refetch()} />;
  const n = (s: Promo["state"]) => data.filter((c) => c.state === s).length;
  const list = data.filter((c) => !show || c.state === SHOW_STATE[show]).sort((a, b) => ORDER[a.state] - ORDER[b.state]);
  const chip = (id: Show, label: string, count: number) => (
    <Link
      key={id || "all"}
      to={`?tab=promos${id ? `&show=${id}` : ""}`}
      aria-current={show === id ? "page" : undefined}
      className={cn("rounded-full px-3 py-1 text-xs font-semibold", show === id ? "bg-stone-900 text-white" : "border border-stone-300 bg-white text-stone-700 hover:bg-stone-100")}
    >
      {t(label)} ({count})
    </Link>
  );
  return (
    <>
      <div className="flex flex-wrap gap-2">
        {chip("", "All", data.length)}
        {chip("active", "Active", n("active"))}
        {chip("used-up", "Fully used", n("used"))}
        {chip("expired", "Expired", n("expired"))}
      </div>
      {list.length ? (
        <div className="mt-4 grid gap-3 sm:grid-cols-2">{list.map((c) => <PromoCard key={c.code} promo={c} />)}</div>
      ) : (
        <div className="mt-4"><EmptyState icon="🎟️" title={t("No promotions here.")} /></div>
      )}
    </>
  );
}

function PromoCard({ promo: c }: { promo: Promo }) {
  const { t, lang } = useI18n();
  const apply = useApplyPromo();
  const [label, cls] = PROMO_BADGE[c.state];
  const dim = c.state !== "active";
  const max = c.maxUses ?? 0;
  const used = c.used ?? 0;
  const pct = max ? Math.min(100, (used / max) * 100) : 0;
  const end = c.expiresAt ? new Date(`${c.expiresAt.slice(0, 10)}T23:59:59+08:00`) : null;
  const daysLeft = end ? Math.ceil((end.getTime() - Date.now()) / 864e5) : null;
  return (
    <article className={cn("flex flex-col rounded-xl bg-white p-4 ring-1", dim ? "opacity-70 ring-stone-200" : "ring-brand-100")}>
      <div className="flex items-start justify-between gap-2">
        <div>
          <p className="text-sm font-bold">{c.title}</p>
          <p className={cn("font-mono text-xs tracking-wide", dim ? "text-stone-500 line-through" : "text-brand-700")}>{c.code}</p>
          <p className="mt-0.5 text-xs text-stone-600">{c.label}</p>
        </div>
        <span className={cn("shrink-0 rounded-full px-2 py-0.5 text-[10px] font-semibold", cls)}>{t(label)}</span>
      </div>
      <div className="mt-3">
        <div className="flex justify-between text-[11px] text-stone-600">
          <span>{t("Used")} <strong className="text-stone-900">{used}/{max || "∞"}</strong></span>
          <span>{c.state === "expired" ? "—" : max ? t("{n} left", { n: c.remaining ?? Math.max(0, max - used) }) : t("Unlimited")}</span>
        </div>
        <div className="mt-1 h-1.5 overflow-hidden rounded-full bg-stone-100" role="progressbar" aria-label={t("{code} uses", { code: c.code })} aria-valuemin={0} aria-valuemax={max || undefined} aria-valuenow={used}>
          <div className={cn("h-full rounded-full", dim ? "bg-stone-400" : "bg-brand-600")} style={{ width: `${pct}%` }} />
        </div>
      </div>
      <p className="mt-2 text-[11px] text-stone-500">
        {c.expiresAt ? (
          c.state === "expired" ? (
            t("Expired on {date}", { date: formatDate(c.expiresAt, lang) })
          ) : (
            <>
              {t("Use by {date}", { date: formatDate(c.expiresAt, lang) })}
              {daysLeft != null && daysLeft <= 7 && (
                <> · <span className="font-semibold text-amber-700">{daysLeft === 1 ? t("1 day left") : t("{n} days left", { n: daysLeft })}</span></>
              )}
            </>
          )
        ) : (
          t("No expiry")
        )}
        {c.min ? ` · ${t("Min. spend {amount}", { amount: formatRM(c.min) })}` : ""}
      </p>
      {c.state === "active" && (
        <button
          type="button"
          className="btn btn-primary btn-sm mt-3"
          disabled={apply.isPending}
          onClick={() => apply.mutate(c.code, { onSuccess: (r) => toast.success(r.message), onError: (e) => toast.error(errorMessage(e)) })}
        >
          {apply.isPending && <Spinner className="text-white" />} {t("Apply to cart")}
        </button>
      )}
    </article>
  );
}
