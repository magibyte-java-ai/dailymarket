/* Small building blocks shared by the admin catalogue pages. */
import { useEffect, useRef, useState, type ReactNode } from "react";
import type { FieldValues, Path, UseFormSetError } from "react-hook-form";
import { ImagePlus, Lock } from "lucide-react";
import { toast } from "sonner";
import { errorMessage, isApiError } from "@/api/errors";
import { useAuth } from "@/auth/AuthProvider";
import { EmptyState } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useUploadMedia } from "../api";

export function usePageTitle(title: string) {
  useEffect(() => {
    document.title = `${title} | DailyMarket Admin`;
  }, [title]);
}

/** Page body shown when the staff role lacks the permission (the nav hides the link, but URLs can be typed). */
export function RequirePerm({ perm, children }: { perm: string; children: ReactNode }) {
  const { can } = useAuth();
  const { t } = useI18n();
  if (!can(perm)) return <EmptyState icon={<Lock className="size-10 text-muted-foreground" />} title={t("No access")} text={t("Your role can't open this page. Ask an owner for the “{perm}” permission.", { perm })} />;
  return <>{children}</>;
}

export function FieldError({ message, id }: { message?: string; id?: string }) {
  return message ? <span id={id} className="field-error" role="alert">{message}</span> : null;
}

export function Field({ label, error, hint, required, className, children, htmlFor }: {
  label: ReactNode; error?: string; hint?: ReactNode; required?: boolean; className?: string; children: ReactNode; htmlFor?: string;
}) {
  return (
    <div className={cn("field", className)}>
      <label className="field-label" htmlFor={htmlFor}>
        {label}
        {required && <span className="text-destructive"> *</span>}
      </label>
      {children}
      {hint && !error && <span className="field-hint">{hint}</span>}
      <FieldError message={error} />
    </div>
  );
}

export function Section({ title, description, actions, children, id, className }: { title: ReactNode; description?: ReactNode; actions?: ReactNode; children: ReactNode; id?: string; className?: string }) {
  return (
    <section id={id} className={cn("card scroll-mt-20", className)} aria-labelledby={id ? `${id}-t` : undefined}>
      <div className="mb-4 flex flex-wrap items-start justify-between gap-2">
        <div>
          <h2 id={id ? `${id}-t` : undefined} className="card-title">{title}</h2>
          {description && <p className="card-sub mt-0.5">{description}</p>}
        </div>
        {actions}
      </div>
      {children}
    </section>
  );
}

/**
 * Maps an API 400's `fields` onto react-hook-form errors. Returns true when at least one field matched;
 * otherwise the caller shows the message (toast or banner).
 */
export function applyApiErrors<T extends FieldValues>(err: unknown, setError: UseFormSetError<T>, known?: readonly string[]): boolean {
  if (!isApiError(err) || !Object.keys(err.fields).length) return false;
  let matched = false;
  for (const [field, message] of Object.entries(err.fields)) {
    if (known && !known.some((k) => field === k || field.startsWith(`${k}.`))) continue;
    setError(field as Path<T>, { type: "server", message });
    matched = true;
  }
  return matched;
}

/** Shows an API error as a toast (for mutations marked silent whose form couldn't place it on a field). */
export const toastError = (err: unknown) => toast.error(errorMessage(err));

/** Saves text as a download (CSV template, export). */
export function downloadText(filename: string, text: string, type = "text/csv;charset=utf-8") {
  const url = URL.createObjectURL(new Blob(["﻿" + text], { type }));
  const a = Object.assign(document.createElement("a"), { href: url, download: filename });
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

const MAX_SIDE = 1200;
/** Shrinks a photo to at most 1200 px (JPEG 85%, white background) before upload, like the prototype. Falls back to the original file. */
export async function resizeImage(file: File): Promise<Blob> {
  if (typeof createImageBitmap !== "function") return file;
  try {
    const img = await createImageBitmap(file);
    const scale = Math.min(1, MAX_SIDE / Math.max(img.width, img.height));
    if (scale === 1 && file.size < 600_000) return file;
    const canvas = document.createElement("canvas");
    canvas.width = Math.round(img.width * scale);
    canvas.height = Math.round(img.height * scale);
    const ctx = canvas.getContext("2d");
    if (!ctx) return file;
    ctx.fillStyle = "#fff";
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    ctx.drawImage(img, 0, 0, canvas.width, canvas.height);
    const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/jpeg", 0.85));
    return blob ? new File([blob], file.name.replace(/\.\w+$/, ".jpg"), { type: "image/jpeg" }) : file;
  } catch {
    return file;
  }
}

const ACCEPT = ["image/jpeg", "image/png", "image/webp"];

/**
 * Drop zone + file picker that uploads images through admin.media.upload and returns their URLs.
 * Click, keyboard (Enter/Space) or drag and drop.
 */
export function ImageDrop({ onUploaded, multiple = true, max = 8, purpose = "product", label, compact, invalid }: {
  onUploaded: (urls: string[]) => void; multiple?: boolean; max?: number; purpose?: "product" | "banner" | "cut"; label?: string; compact?: boolean; invalid?: boolean;
}) {
  const { t } = useI18n();
  const upload = useUploadMedia();
  const input = useRef<HTMLInputElement>(null);
  const [over, setOver] = useState(false);
  const [busy, setBusy] = useState(0);

  async function handle(files: FileList | File[]) {
    const list = [...files].filter((f) => ACCEPT.includes(f.type));
    if (!list.length) return toast.error(t("Choose JPG, PNG or WebP images."));
    if (list.length > max) toast.error(t("Only {n} more photo(s) fit. Added the first {n}.", { n: max }));
    const urls: string[] = [];
    setBusy(Math.min(list.length, max));
    for (const f of list.slice(0, max)) {
      try {
        const res = await upload.mutateAsync({ file: await resizeImage(f), purpose });
        urls.push(res.url);
      } catch {
        /* toasted by the mutation cache */
      }
      setBusy((n) => n - 1);
    }
    if (urls.length) onUploaded(urls);
  }

  return (
    <div
      role="button"
      tabIndex={0}
      aria-label={label ?? t("Upload photos")}
      aria-busy={busy > 0}
      onClick={() => input.current?.click()}
      onKeyDown={(e) => (e.key === "Enter" || e.key === " ") && (e.preventDefault(), input.current?.click())}
      onDragOver={(e) => {
        e.preventDefault();
        setOver(true);
      }}
      onDragLeave={() => setOver(false)}
      onDrop={(e) => {
        e.preventDefault();
        setOver(false);
        void handle(e.dataTransfer.files);
      }}
      className={cn(
        "flex cursor-pointer flex-col items-center justify-center gap-1 rounded-xl border-2 border-dashed p-3 text-center transition hover:border-brand-600 hover:bg-brand-50/40",
        compact ? "h-24 w-36" : "aspect-square",
        over ? "border-brand-600 bg-brand-50" : invalid ? "border-destructive bg-red-50/40" : "border-input",
      )}
    >
      <span className="flex size-9 items-center justify-center rounded-full bg-brand-50 text-brand-700"><ImagePlus className="size-5" /></span>
      <span className="text-sm font-semibold">{busy ? t("Uploading…") : (label ?? t("Upload photos"))}</span>
      {!compact && <span className="text-[11px] text-muted-foreground">{t("Click or drop files here")}</span>}
      <input
        ref={input}
        type="file"
        className="sr-only"
        accept={ACCEPT.join(",")}
        multiple={multiple}
        tabIndex={-1}
        onClick={(e) => e.stopPropagation()}
        onChange={(e) => {
          if (e.target.files) void handle(e.target.files);
          e.target.value = "";
        }}
      />
    </div>
  );
}

/** Banner backgrounds (ids from the seed's bannerThemes), as Tailwind classes the build can see. */
export const BANNER_THEMES: Record<string, { label: string; cls: string; text: string }> = {
  teal: { label: "Teal", cls: "bg-gradient-to-r from-brand-600 to-brand-800", text: "text-white" },
  orange: { label: "Deal orange", cls: "bg-gradient-to-r from-deal to-rose-500", text: "text-white" },
  amber: { label: "Amber", cls: "bg-gradient-to-r from-amber-500 to-orange-600", text: "text-white" },
  navy: { label: "Navy", cls: "bg-gradient-to-r from-slate-700 to-slate-900", text: "text-white" },
  light: { label: "Light", cls: "bg-gradient-to-r from-brand-50 to-emerald-100", text: "text-stone-900" },
};

/** The home page slide, as the shopper will see it. */
export function BannerPreview({ banner, className }: { banner: { title?: string; text?: string; cta?: string; theme?: string; image?: string | null }; className?: string }) {
  const th = BANNER_THEMES[banner.theme ?? "teal"] ?? BANNER_THEMES.teal;
  return (
    <div className={cn("relative flex min-h-36 items-center overflow-hidden rounded-2xl p-5 sm:p-7", th.cls, th.text, className)}>
      <div className="relative z-10 max-w-[60%] space-y-2">
        <p className="text-lg leading-tight font-bold sm:text-2xl">{banner.title || "Headline"}</p>
        {banner.text && <p className="text-sm opacity-90">{banner.text}</p>}
        {banner.cta && <span className="inline-flex rounded-full bg-white px-4 py-1.5 text-sm font-semibold text-brand-800">{banner.cta}</span>}
      </div>
      {banner.image && <img src={banner.image} alt="" className="absolute top-1/2 right-3 hidden h-[85%] w-2/5 -translate-y-1/2 object-contain sm:block" />}
    </div>
  );
}

export function Stars({ rating, className }: { rating: number; className?: string }) {
  return (
    <span className={cn("text-amber-500", className)} aria-label={`${rating} out of 5`}>
      {"★".repeat(rating)}
      <span className="text-stone-300">{"★".repeat(5 - rating)}</span>
    </span>
  );
}

/** Pill tabs used as list filters ("All · Low stock · Out of stock"). */
export function FilterPills({ value, onChange, options, label }: { value: string; onChange: (v: string) => void; options: [string, string, number?][]; label: string }) {
  return (
    <div className="flex flex-wrap gap-2" role="group" aria-label={label}>
      {options.map(([k, l, n]) => (
        <button key={k || "all"} type="button" aria-pressed={value === k} onClick={() => onChange(k)} className={cn("chip", value === k && "chip-active")}>
          {l}
          {n != null && <span className="text-muted-foreground">({n})</span>}
        </button>
      ))}
    </div>
  );
}
