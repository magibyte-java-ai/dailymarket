import { useState } from "react";
import { toast } from "sonner";
import { useListParams } from "@/components/admin/useListParams";
import { ConfirmButton, PageHeader, StatCard, StatusBadge } from "@/components/admin/parts";
import { EmptyState, ErrorState, LoadingBlock, ProductImage, Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatDate } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useAdminReviews, useDeleteReview, useDeleteReviewComment, useReplyReview, useSetReviewStatus } from "../api";
import { RequirePerm, Stars, usePageTitle } from "../components/common";
import type { AdminReview } from "../types";

export default function ReviewsAdminPage() {
  return (
    <RequirePerm perm="customers">
      <Reviews />
    </RequirePerm>
  );
}

function Reviews() {
  const { t } = useI18n();
  usePageTitle(t("Reviews"));
  const list = useListParams({ sort: "date,desc", pageSize: 100 });
  const reviews = useAdminReviews(list.query);
  const c = reviews.data?.meta.counts;
  const meta = reviews.data?.meta;
  const pages = meta ? Math.max(1, Math.ceil(meta.total / meta.pageSize)) : 1;
  const [q, setQ] = useState(list.get("q"));
  const show = list.get("show");
  const FILTERS: [string, string, number | undefined][] = [["", t("All"), c?.all], ["unreplied", t("Needs reply (≤ 3★)"), c?.unreplied], ["low", t("Low ratings (1–2★)"), c?.low], ["photos", t("With photos"), c?.photos], ["hidden", t("Hidden"), c?.hidden]];

  return (
    <div className="space-y-4">
      <PageHeader title={t("Reviews")} />
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatCard label={t("Published reviews")} value={c?.published ?? "–"} />
        <StatCard label={t("Average rating")} value={c ? `${c.average.toFixed(2)} ★` : "–"} />
        <StatCard label={t("Need a reply")} value={c?.unreplied ?? "–"} />
        <StatCard label={t("Hidden")} value={c?.hidden ?? "–"} />
      </div>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-2" role="group" aria-label={t("Show")}>
          {FILTERS.map(([k, l, n]) => (
            <button key={k || "all"} type="button" aria-pressed={show === k} onClick={() => list.setFilter("show", k || null)} className={cn("rounded-full border px-3 py-1 text-xs font-semibold", show === k ? "border-brand-600 bg-brand-50 text-brand-700" : "border-input hover:border-brand-600")}>
              {l} ({n ?? "–"})
            </button>
          ))}
        </div>
        <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); list.setFilter("q", q.trim() || null); }}>
          <input className="input h-9 w-56" value={q} onChange={(e) => setQ(e.target.value)} placeholder={t("Search reviews")} aria-label={t("Search reviews")} />
          <button className="btn btn-outline btn-sm h-9">{t("Search")}</button>
          {reviews.isFetching && reviews.data && <Spinner className="size-4 self-center" />}
        </form>
      </div>
      {reviews.isPending ? (
        <LoadingBlock />
      ) : reviews.error ? (
        <ErrorState error={reviews.error} onRetry={() => void reviews.refetch()} />
      ) : !reviews.data.items.length ? (
        <EmptyState icon="⭐" title={t("No reviews here")} text={t("Try another filter.")} action={<button className="btn btn-outline btn-sm" onClick={() => { setQ(""); list.reset(); }}>{t("All reviews")}</button>} />
      ) : (
        <>
          <ul className="card divide-y p-0">{reviews.data.items.map((r) => <ReviewRow key={r.id} r={r} />)}</ul>
          {pages > 1 && meta && (
            <div className="flex items-center justify-end gap-2 text-xs text-muted-foreground">
              <button className="btn btn-outline btn-sm" disabled={meta.page <= 1} onClick={() => list.setPage(meta.page - 1)}>{t("Previous")}</button>
              <span>{t("Page {p} of {n}", { p: meta.page, n: pages })}</span>
              <button className="btn btn-outline btn-sm" disabled={meta.page >= pages} onClick={() => list.setPage(meta.page + 1)}>{t("Next")}</button>
            </div>
          )}
        </>
      )}
    </div>
  );
}

function ReviewRow({ r }: { r: AdminReview }) {
  const { t, lang } = useI18n();
  const status = useSetReviewStatus();
  const reply = useReplyReview();
  const del = useDeleteReview();
  const delComment = useDeleteReviewComment();
  const [replying, setReplying] = useState(false);
  const [text, setText] = useState(r.reply?.text ?? "");
  const hidden = r.status === "hidden";

  return (
    <li className={cn("p-4", hidden && "bg-muted/50")}>
      <div className="flex flex-wrap items-start gap-3">
        <a href={`/product/${encodeURIComponent(r.productId)}`} target="_blank" rel="noreferrer" className="shrink-0">
          <ProductImage src={r.productImage} alt={r.productName} className="size-12 rounded-lg border bg-white text-2xl" />
        </a>
        <div className="min-w-0 flex-1">
          <p className="flex flex-wrap items-center gap-2 text-sm">
            <Stars rating={r.rating} />
            <strong>{r.title || t("(no title)")}</strong>
            {hidden && <StatusBadge tone="gray">{t("Hidden")}</StatusBadge>}
            {r.verified && <span className="text-[11px] font-semibold text-green-700">✓ {t("Verified purchase")}</span>}
          </p>
          <p className="text-xs text-muted-foreground">{r.author} · {formatDate(r.date, lang)} · {t("on")} <a className="text-brand-700 hover:underline" href={`/product/${encodeURIComponent(r.productId)}`} target="_blank" rel="noreferrer">{r.productName.split("|")[0].trim()}</a> · 👍 {r.helpful}</p>
          <p className="mt-1 text-sm whitespace-pre-line">{r.text}</p>
          {r.photos.length > 0 && <div className="mt-2 flex flex-wrap gap-2">{r.photos.map((s) => <img key={s} src={s} alt={t("Review photo")} className="size-14 rounded border bg-white object-cover" />)}</div>}
          {r.reply && !replying && (
            <div className="mt-2 rounded-lg border-l-4 border-brand-600 bg-brand-50/60 p-2 text-xs"><strong>{t("Your reply")} · {formatDate(r.reply.at, lang)}:</strong> {r.reply.text}</div>
          )}
          {r.comments.length > 0 && (
            <ul className="mt-2 space-y-1 border-l-2 pl-3 text-xs">
              {r.comments.map((c) => (
                <li key={c.id} className="flex items-start justify-between gap-2">
                  <span><strong>{c.author}</strong>: {c.text} <span className="text-muted-foreground">{formatDate(c.at, lang)}</span></span>
                  <ConfirmButton className="shrink-0 text-destructive hover:underline" title={t("Remove this comment?")} confirmLabel={t("Remove")} onConfirm={() => delComment.mutate({ id: r.id, commentId: c.id }, { onSuccess: () => toast.success(t("Comment removed.")) })}>
                    {t("Remove")}
                  </ConfirmButton>
                </li>
              ))}
            </ul>
          )}
          {replying && (
            <form
              className="mt-3 space-y-2"
              onSubmit={(e) => {
                e.preventDefault();
                reply.mutate({ id: r.id, text: text.trim() }, {
                  onSuccess: () => {
                    toast.success(text.trim() ? t("Reply posted.") : t("Reply removed."));
                    setReplying(false);
                  },
                });
              }}
            >
              <label className="field">
                <span className="field-label">{t("Public reply from DailyMarket")}</span>
                <textarea rows={3} maxLength={600} className="input h-auto py-2" placeholder={t("Thank the customer and say what you'll do.")} value={text} onChange={(e) => setText(e.target.value)} />
                <span className="field-hint">{t("Shown under the review on the product page. Leave empty and save to remove the reply.")}</span>
              </label>
              <div className="flex gap-2">
                <button className="btn btn-primary btn-sm" disabled={reply.isPending}>{t("Save reply")}</button>
                <button type="button" className="btn btn-ghost btn-sm" onClick={() => { setReplying(false); setText(r.reply?.text ?? ""); }}>{t("Cancel")}</button>
              </div>
            </form>
          )}
        </div>
        <div className="flex shrink-0 flex-wrap gap-2">
          {!replying && <button className="btn btn-secondary btn-sm" onClick={() => setReplying(true)}>{r.reply ? t("Edit reply") : t("Reply")}</button>}
          <button className="btn btn-outline btn-sm" disabled={status.isPending} onClick={() => status.mutate({ id: r.id, status: hidden ? "published" : "hidden" }, { onSuccess: () => toast.success(hidden ? t("Review published.") : t("Review hidden from the shop.")) })}>
            {hidden ? t("Publish") : t("Hide")}
          </button>
          <ConfirmButton
            className="btn btn-ghost btn-sm text-destructive"
            title={t("Delete this review?")}
            description={t("“{x}” by {author} will be removed with its comments. To keep it but take it off the shop, use Hide instead.", { x: r.title || r.text.slice(0, 60), author: r.author })}
            confirmLabel={t("Delete review")}
            onConfirm={() => del.mutate(r.id, { onSuccess: () => toast.success(t("Review deleted.")) })}
          >
            {t("Delete")}
          </ConfirmButton>
        </div>
      </div>
    </li>
  );
}
