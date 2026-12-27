import { useState, type FormEvent } from "react";
import { Link, useLocation } from "react-router";
import { toast } from "sonner";
import type { Review } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import { Dialog, DialogContent, DialogTitle } from "@/components/ui/dialog";
import { useI18n } from "@/i18n";
import { formatDate } from "@/lib/format";
import { useAddReviewComment, useMarkHelpful } from "../api";
import { Stars } from "./Stars";

/** One review: stars, title, author, date, verified badge, text, photos, store reply, helpful vote, comments. */
export function ReviewItem({ review: r, productId }: { review: Review; productId: string }) {
  const { t, lang } = useI18n();
  const { isLoggedIn, isAdmin } = useAuth();
  const { pathname, search } = useLocation();
  const helpful = useMarkHelpful(productId);
  const comment = useAddReviewComment(productId);
  const [showComments, setShowComments] = useState(false);
  const [text, setText] = useState("");
  const [photo, setPhoto] = useState<string | null>(null);
  const comments = r.comments ?? [];

  const post = (e: FormEvent) => {
    e.preventDefault();
    if (text.trim().length < 2) {
      toast.error(t("Write a comment first."));
      return;
    }
    comment.mutate({ reviewId: r.id, text: text.trim() }, { onSuccess: () => { setText(""); toast.success(t("Comment posted.")); } });
  };

  return (
    <li className="py-4">
      <div className="flex flex-wrap items-center gap-2">
        <Stars value={r.rating} />
        {r.title && <span className="font-semibold">{r.title}</span>}
      </div>
      <p className="mt-0.5 text-xs text-stone-500">
        {r.author} · {formatDate(r.date, lang)}
        {r.verified && (
          <>
            {" · "}
            <span className="font-semibold text-emerald-700">✓ {t("Verified purchase")}</span>
          </>
        )}
      </p>
      <p className="mt-2 text-sm whitespace-pre-line text-stone-800">{r.text}</p>

      {r.photos.length > 0 && (
        <div className="mt-2 flex gap-2">
          {r.photos.map((src, i) => (
            <button key={i} type="button" onClick={() => setPhoto(src)} className="size-20 overflow-hidden rounded-lg border border-stone-200 bg-white" aria-label={t("Open customer photo {n}", { n: i + 1 })}>
              <img src={src} alt="" loading="lazy" className="h-full w-full object-cover" />
            </button>
          ))}
        </div>
      )}

      {r.reply && (
        <div className="mt-3 rounded-lg border-l-4 border-brand-600 bg-brand-50/60 p-3 text-sm">
          <p className="text-xs font-bold text-brand-800">{t("Reply from DailyMarket")} · {formatDate(r.reply.at, lang)}</p>
          <p className="mt-1 text-stone-800">{r.reply.text}</p>
        </div>
      )}

      <div className="mt-2 flex flex-wrap items-center gap-2 text-xs">
        {r.mine ? (
          <span className="text-xs text-stone-500">👍 {t("{n} found this helpful · Your review", { n: r.helpful })}</span>
        ) : (
          <button type="button" className="btn btn-outline btn-sm" disabled={r.votedHelpful || helpful.isPending} aria-pressed={!!r.votedHelpful} onClick={() => helpful.mutate(r.id)}>
            👍 {t("Helpful")}
            {r.helpful ? ` (${r.helpful})` : ""}
          </button>
        )}
        <button type="button" className="btn btn-ghost btn-sm" aria-expanded={showComments} onClick={() => setShowComments((s) => !s)}>
          💬 {comments.length ? (comments.length === 1 ? t("1 comment") : t("{n} comments", { n: comments.length })) : t("Comment")}
        </button>
      </div>

      {showComments && (
        <div className="mt-2 space-y-2 border-l-2 border-stone-200 pl-4">
          {comments.length ? (
            comments.map((c) => (
              <div key={c.id} className="text-sm">
                <p className="text-xs">
                  <strong>{c.author}</strong>
                  {c.staff && <span className="ml-1 rounded bg-brand-50 px-1 text-[10px] font-semibold text-brand-700">DailyMarket</span>} · <span className="text-stone-500">{formatDate(c.at, lang)}</span>
                </p>
                <p className="text-stone-800">{c.text}</p>
              </div>
            ))
          ) : (
            <p className="text-xs text-stone-500">{t("No comments yet.")}</p>
          )}
          {isLoggedIn && !isAdmin ? (
            <form onSubmit={post} className="flex gap-2">
              <input value={text} onChange={(e) => setText(e.target.value)} maxLength={500} placeholder={t("Add a comment…")} aria-label={t("Add a comment")} className="input h-9 flex-1" />
              <button className="btn btn-secondary btn-sm h-9" disabled={comment.isPending}>{t("Post")}</button>
            </form>
          ) : (
            <Link to={`/login?next=${encodeURIComponent(pathname + search)}`} className="btn btn-link btn-sm">{t("Log in to comment")}</Link>
          )}
        </div>
      )}

      <Dialog open={!!photo} onOpenChange={(o) => !o && setPhoto(null)}>
        <DialogContent className="p-2 sm:max-w-2xl">
          <DialogTitle className="sr-only">{t("Customer photo")}</DialogTitle>
          {photo && <img src={photo} alt={t("Customer photo")} className="max-h-[80dvh] w-full rounded object-contain" />}
        </DialogContent>
      </Dialog>
    </li>
  );
}
