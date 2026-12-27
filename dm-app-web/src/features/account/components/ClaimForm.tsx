import { useState } from "react";
import { useFieldArray, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Link } from "react-router";
import { Plus, X } from "lucide-react";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import type { Order } from "@/api/types";
import { Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useCreateClaim, useUploadClaimPhoto } from "../api";
import { resizeImage } from "../photos";
import { CLAIM_REASONS, claimSchema, type ClaimFormValues } from "../schemas";
import type { Claim } from "../types";

const MAX_PHOTOS = 5;
const RESOLUTIONS = [
  ["wallet", "Wallet credit", "Instant, use on your next order"],
  ["original", "Refund", "To your original payment, 3–7 working days"],
  ["replace", "Replace", "Add to your next delivery"],
] as const;

/**
 * Report a problem with a delivered order (prototype customer-ext.js report form): which items (quantity + reason),
 * what happened, photos, how to fix it (claims.create).
 */
export function ClaimForm({ order, existing, onDone, cancelTo }: { order: Order; existing: Claim[]; onDone: (c: Claim) => void; cancelTo: string }) {
  const { t } = useI18n();
  const create = useCreateClaim(order.id);
  const upload = useUploadClaimPhoto();
  const [photos, setPhotos] = useState<string[]>([]);
  const [uploading, setUploading] = useState(0);

  // quantity left per order line after earlier (not rejected) reports
  const claimed = new Map<number, number>();
  existing.filter((c) => c.status !== "rejected").forEach((c) => c.items.forEach((i) => claimed.set(i.index, (claimed.get(i.index) ?? 0) + i.qty)));

  const { control, register, handleSubmit, watch, setError, formState: { errors } } = useForm<ClaimFormValues>({
    resolver: zodResolver(claimSchema),
    defaultValues: {
      items: order.items.map((it, index) => ({ index, picked: false, qty: 1, max: Math.max(0, it.qty - (claimed.get(index) ?? 0)), reason: CLAIM_REASONS[0] })),
      note: "",
      resolution: "wallet",
    },
  });
  const { fields } = useFieldArray({ control, name: "items" });
  const items = watch("items");

  const addPhotos = async (files: FileList | null) => {
    const list = [...(files ?? [])].slice(0, MAX_PHOTOS - photos.length);
    for (const file of list) {
      setUploading((n) => n + 1);
      try {
        const blob = await resizeImage(file);
        const { url } = await upload.mutateAsync(blob);
        setPhotos((p) => [...p, url]);
      } catch {
        /* the upload mutation already showed a toast */
      } finally {
        setUploading((n) => n - 1);
      }
    }
  };

  const submit = handleSubmit(
    (v) => {
      const picked = (v.items ?? []).filter((i) => i.picked).map((i) => ({ index: i.index, qty: i.qty, reason: i.reason }));
      create.mutate(
        { items: picked, note: v.note, photos, resolution: v.resolution },
        {
          onSuccess: (c) => {
            toast.success(t("Thanks. Report {id} sent. We'll reply within 24 hours.", { id: c.id }));
            onDone(c);
          },
          onError: (e) => {
            if (isApiError(e) && Object.keys(e.fields).length) {
              // server fields are "items.<k>.qty" where k counts the picked items; map back to the order line
              const pickedIdx = (v.items ?? []).filter((i) => i.picked).map((i) => i.index);
              for (const [key, msg] of Object.entries(e.fields)) {
                const m = /^items\.(\d+)\.(qty|reason|index)$/.exec(key);
                if (m) setError(`items.${pickedIdx[Number(m[1])] ?? 0}.${m[2] === "index" ? "picked" : (m[2] as "qty" | "reason")}`, { message: msg });
                else if (key === "resolution") setError("resolution", { message: msg });
                else setError("root", { message: msg });
              }
              return;
            }
            toast.error(errorMessage(e));
          },
        },
      );
    },
    (errs) => {
      const e = errs.items as { message?: string; root?: { message?: string } } | undefined;
      const msg = e?.message ?? e?.root?.message;
      if (msg) toast.error(t(msg));
    },
  );

  const itemsError = errors.items as { message?: string; root?: { message?: string } } | undefined;
  const listError = itemsError?.message ?? itemsError?.root?.message;

  return (
    <form onSubmit={submit} noValidate className="card space-y-4" aria-label={t("Report a problem with order {id}", { id: order.id })}>
      <fieldset>
        <legend className="field-label">{t("Which items?")}</legend>
        <ul className="divide-y divide-stone-100">
          {fields.map((f, k) => {
            const it = order.items[f.index];
            const row = items?.[k];
            const max = row?.max ?? 0;
            const err = errors.items?.[k];
            return (
              <li key={f.id} className="grid items-center gap-2 py-2 sm:grid-cols-[auto_1fr_8rem_12rem]">
                <input type="checkbox" className="size-4 accent-brand-600" disabled={max === 0} aria-label={it.name} {...register(`items.${k}.picked`)} />
                <span className="text-sm">
                  <span className="font-semibold">{it.name.split("|")[0]}</span>
                  <span className="block text-xs text-stone-500">
                    {it.variant}{it.cut ? ` · ${it.cut}` : ""} · {formatRM(it.lineTotal)}
                    {max === 0 && ` · ${t("already reported")}`}
                  </span>
                </span>
                <select className={cn("input h-9", err?.qty && "input-invalid")} aria-label={t("Quantity")} {...register(`items.${k}.qty`, { valueAsNumber: true })}>
                  {Array.from({ length: Math.max(1, max) }, (_, n) => <option key={n} value={n + 1}>{t("{n} of {total}", { n: n + 1, total: it.qty })}</option>)}
                </select>
                <select className={cn("input h-9", err?.reason && "input-invalid")} aria-label={t("Reason")} {...register(`items.${k}.reason`)}>
                  {CLAIM_REASONS.map((r) => <option key={r} value={r}>{t(r)}</option>)}
                </select>
                {(err?.qty || err?.reason || err?.picked) && (
                  <span className="field-error sm:col-span-4" role="alert">{t(err.qty?.message ?? err.reason?.message ?? err.picked?.message ?? "")}</span>
                )}
              </li>
            );
          })}
        </ul>
        {listError && <p className="field-error" role="alert">{t(listError)}</p>}
      </fieldset>

      <label className="field">
        <span className="field-label">{t("What happened?")}</span>
        <textarea rows={3} className="input h-auto py-2" placeholder={t("e.g. The prawns smelled off when I opened the box.")} {...register("note")} />
        {errors.note && <span className="field-error" role="alert">{t(errors.note.message ?? "")}</span>}
      </label>

      <div>
        <span className="field-label" id="photos-label">{t("Photos (helps us decide faster)")}</span>
        <div className="flex flex-wrap gap-2" role="group" aria-labelledby="photos-label">
          {photos.map((src, i) => (
            <span key={i} className="relative size-16 overflow-hidden rounded-lg border border-stone-200 bg-white">
              <img src={src} alt={t("Photo {n}", { n: i + 1 })} className="size-full object-cover" />
              <button type="button" className="absolute right-0.5 top-0.5 rounded-full bg-black/60 p-0.5 text-white" aria-label={t("Remove photo {n}", { n: i + 1 })} onClick={() => setPhotos((p) => p.filter((_, j) => j !== i))}>
                <X className="size-3" />
              </button>
            </span>
          ))}
          {uploading > 0 && <span className="flex size-16 items-center justify-center rounded-lg border border-stone-200"><Spinner /></span>}
          {photos.length + uploading < MAX_PHOTOS && (
            <label className="flex size-16 cursor-pointer items-center justify-center rounded-lg border-2 border-dashed border-stone-300 text-stone-500 hover:border-brand-600 focus-within:ring-2 focus-within:ring-brand-600">
              <Plus className="size-5" />
              <span className="sr-only">{t("Add photos")}</span>
              <input type="file" accept="image/*" multiple className="sr-only" onChange={(e) => { void addPhotos(e.target.files); e.target.value = ""; }} />
            </label>
          )}
        </div>
      </div>

      <fieldset>
        <legend className="field-label">{t("How should we fix it?")}</legend>
        <div className="grid gap-2 sm:grid-cols-3">
          {RESOLUTIONS.map(([id, label, desc]) => (
            <label key={id} className="flex cursor-pointer items-start gap-2 rounded-xl border border-stone-200 p-3 has-[:checked]:border-brand-600 has-[:checked]:bg-brand-50">
              <input type="radio" value={id} className="mt-1 accent-brand-600" {...register("resolution")} />
              <span className="text-sm">
                <span className="block font-semibold">{t(label)}</span>
                <span className="block text-xs text-stone-500">{t(desc)}</span>
              </span>
            </label>
          ))}
        </div>
        {errors.resolution && <p className="field-error" role="alert">{t(errors.resolution.message ?? "")}</p>}
      </fieldset>

      {errors.root && <p className="field-error" role="alert">{errors.root.message}</p>}
      <div className="flex justify-end gap-2">
        <Link to={cancelTo} className="btn btn-outline">{t("Cancel")}</Link>
        <button className="btn btn-primary" disabled={create.isPending || uploading > 0}>
          {create.isPending && <Spinner className="text-white" />} {t("Send report")}
        </button>
      </div>
    </form>
  );
}
