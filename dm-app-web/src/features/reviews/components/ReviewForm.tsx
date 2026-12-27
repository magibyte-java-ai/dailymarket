import { useEffect, useRef, useState } from "react";
import { Link } from "react-router";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { Loader2, Plus, Star } from "lucide-react";
import { toast } from "sonner";
import type { Review } from "@/api/types";
import { errorMessage, isApiError } from "@/api/errors";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useSaveReview, useUploadReviewPhoto } from "../api";
import { MAX_REVIEW_PHOTOS, MIN_REVIEW_TEXT, RATING_WORDS } from "../lib";
import { resizeImage } from "../resizeImage";

const schema = z.object({
  rating: z.number().int().min(1, "Choose a star rating.").max(5),
  title: z.string().max(80).optional(),
  text: z.string().trim().min(MIN_REVIEW_TEXT, "Write at least 10 characters.").max(1000),
});
type FormValues = z.infer<typeof schema>;

interface Props {
  productId: string;
  /** the shopper's own review → edit mode */
  mine: Review | null;
  verifiedBuyer: boolean;
  /** where Cancel goes (the product page without ?review=1) */
  cancelHref: string;
  onDone: () => void;
}

/** Write / edit a review inline on the product page (prototype reviews.js form): stars, title, text, up to 3 photos. */
export function ReviewForm({ productId, mine, verifiedBuyer, cancelHref, onDone }: Props) {
  const { t } = useI18n();
  const save = useSaveReview(productId);
  const upload = useUploadReviewPhoto();
  const root = useRef<HTMLFormElement>(null);
  const [photos, setPhotos] = useState<string[]>(mine?.photos ?? []);
  const [uploading, setUploading] = useState(0);
  const [formError, setFormError] = useState<string | null>(null);
  const { register, handleSubmit, control, setError, formState: { errors } } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: { rating: mine?.rating ?? 0, title: mine?.title ?? "", text: mine?.text ?? "" },
  });

  // like the prototype, the form scrolls into view when it opens
  useEffect(() => {
    const id = setTimeout(() => root.current?.scrollIntoView?.({ behavior: "smooth", block: "center" }), 150);
    return () => clearTimeout(id);
  }, []);

  const addFiles = async (files: FileList | null) => {
    const list = [...(files ?? [])].filter((f) => /^image\//.test(f.type)).slice(0, MAX_REVIEW_PHOTOS - photos.length);
    for (const f of list) {
      setUploading((n) => n + 1);
      try {
        const { url } = await upload.mutateAsync(await resizeImage(f));
        setPhotos((p) => (p.length < MAX_REVIEW_PHOTOS ? [...p, url] : p));
      } catch {
        /* toast shown by the mutation cache */
      } finally {
        setUploading((n) => n - 1);
      }
    }
  };

  const onSubmit = handleSubmit((values) => {
    setFormError(null);
    save.mutate(
      { reviewId: mine?.id, input: { rating: values.rating, title: values.title?.trim() ?? "", text: values.text.trim(), photos } },
      {
        onSuccess: () => {
          toast.success(mine ? t("Your review was updated.") : t("Thanks! Your review is now live."));
          onDone();
        },
        onError: (e) => {
          if (isApiError(e) && Object.keys(e.fields).length) {
            for (const [k, msg] of Object.entries(e.fields)) {
              if (k === "rating" || k === "title" || k === "text") setError(k, { message: msg });
              else setFormError(msg);
            }
          } else setFormError(errorMessage(e));
        },
      },
    );
  });

  return (
    <form ref={root} id="write-review" onSubmit={onSubmit} noValidate className="rounded-xl border border-stone-200 p-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="font-bold">{mine ? t("Edit your review") : t("Write a review")}</h3>
        {verifiedBuyer ? (
          <span className="rounded bg-emerald-50 px-2 py-0.5 text-[11px] font-semibold text-emerald-700">✓ {t("You bought this · Verified purchase")}</span>
        ) : (
          <span className="text-[11px] text-stone-500">{t("Reviews from shoppers who received the item get a “Verified purchase” badge.")}</span>
        )}
      </div>

      <Controller
        control={control}
        name="rating"
        render={({ field }) => (
          <fieldset className="mt-3">
            <legend className="field-label">
              {t("Your rating")} <span className="text-rose-600">*</span>
            </legend>
            <div className="flex items-center gap-1" role="radiogroup" aria-label={t("Your rating")}>
              {[1, 2, 3, 4, 5].map((n) => (
                <button
                  key={n}
                  type="button"
                  role="radio"
                  aria-checked={field.value === n}
                  aria-label={n === 1 ? t("1 star") : t("{n} stars", { n })}
                  onClick={() => field.onChange(n)}
                  className="text-amber-500 transition hover:scale-110"
                >
                  <Star className="size-8" fill={n <= field.value ? "currentColor" : "none"} strokeWidth={1.5} />
                </button>
              ))}
              <span className="ml-2 text-sm text-stone-600">{t(RATING_WORDS[field.value] ?? RATING_WORDS[0])}</span>
            </div>
            {errors.rating && <span className="field-error" role="alert">{t(errors.rating.message ?? "")}</span>}
          </fieldset>
        )}
      />

      <div className="form-row mt-3">
        <label className="field">
          <span className="field-label">{t("Title")}</span>
          <input {...register("title")} maxLength={80} placeholder={t("e.g. Very fresh, perfect for steaming")} className="input" />
        </label>
        <label className="field">
          <span className="field-label">
            {t("Your review")} <span className="text-rose-600">*</span>
          </span>
          <textarea
            {...register("text")}
            rows={4}
            maxLength={1000}
            placeholder={t("How was the freshness, cut and packing? How did you cook it?")}
            className={cn("input h-auto py-2", errors.text && "input-invalid")}
            aria-invalid={!!errors.text}
          />
          {errors.text ? <span className="field-error" role="alert">{t(errors.text.message ?? "")}</span> : <span className="field-hint">{t("At least 10 characters.")}</span>}
        </label>
      </div>

      <div className="mt-3">
        <span className="field-label">{t("Photos (optional, up to {n})", { n: MAX_REVIEW_PHOTOS })}</span>
        <div className="flex flex-wrap gap-2">
          {photos.map((src, i) => (
            <span key={src.slice(-40) + i} className="relative size-16 overflow-hidden rounded-lg border border-stone-200 bg-white">
              <img src={src} alt="" className="h-full w-full object-contain" />
              <button
                type="button"
                onClick={() => setPhotos((p) => p.filter((_, k) => k !== i))}
                aria-label={t("Remove photo {n}", { n: i + 1 })}
                className="absolute top-0.5 right-0.5 flex size-5 items-center justify-center rounded-full bg-white/90 text-xs text-rose-600 shadow"
              >
                ✕
              </button>
            </span>
          ))}
          {uploading > 0 && (
            <span className="flex size-16 items-center justify-center rounded-lg border border-stone-200" role="status" aria-label={t("Uploading…")}>
              <Loader2 className="size-5 animate-spin text-brand-600" />
            </span>
          )}
          {photos.length + uploading < MAX_REVIEW_PHOTOS && (
            <label className="flex size-16 cursor-pointer items-center justify-center rounded-lg border-2 border-dashed border-stone-300 text-stone-500 focus-within:ring-2 focus-within:ring-brand-600 hover:border-brand-600">
              <Plus className="size-5" aria-hidden="true" />
              <span className="sr-only">{t("Add photos")}</span>
              <input
                type="file"
                accept="image/jpeg,image/png,image/webp"
                multiple
                className="sr-only"
                onChange={(e) => {
                  void addFiles(e.target.files);
                  e.target.value = "";
                }}
              />
            </label>
          )}
        </div>
      </div>

      {formError && <p className="field-error" role="alert">{formError}</p>}

      <div className="mt-4 flex flex-wrap justify-end gap-2">
        <Link to={cancelHref} replace preventScrollReset className="btn btn-outline">{t("Cancel")}</Link>
        <button type="submit" className="btn btn-primary" disabled={save.isPending || uploading > 0}>
          {mine ? t("Update review") : t("Post review")}
        </button>
      </div>
      <p className="mt-2 text-[11px] text-stone-500">{t("Please keep it about the product. Reviews may be removed if they break our guidelines.")}</p>
    </form>
  );
}
