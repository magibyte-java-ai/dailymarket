import { ChevronLeft, ChevronRight, ImageOff } from "lucide-react";
import type { Product } from "@/api/types";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { galleryImages } from "../lib";


/** Main photo with arrows and dots, and a thumbnail strip. `index` is controlled so picking a cut can show its photo. */
export function ProductGallery({ product, index, onIndexChange }: { product: Product; index: number; onIndexChange: (i: number) => void }) {
  const { t } = useI18n();
  const tiles = galleryImages(product);
  const n = tiles.length;
  const i = n ? ((index % n) + n) % n : 0;

  if (!n) {
    return (
      <div className="flex aspect-[16/10] flex-col items-center justify-center gap-1 rounded-xl border border-stone-100 bg-stone-100 text-stone-400" role="img" aria-label={`${product.name}: ${t("Photo coming soon")}`}>
        {product.emoji ? <span className="text-6xl" aria-hidden="true">{product.emoji}</span> : <ImageOff className="size-8" aria-hidden="true" />}
        <span className="text-[11px] font-medium">{t("Photo coming soon")}</span>
      </div>
    );
  }

  return (
    <div>
      <div className="relative aspect-[16/10] overflow-hidden rounded-xl border border-stone-100 bg-white">
        <img src={tiles[i]} alt={`${product.name}, ${t("photo {i} of {n}", { i: i + 1, n })}`} className="h-full w-full object-contain p-4" decoding="async" />
        {n > 1 && (
          <>
            <button type="button" onClick={() => onIndexChange(i - 1)} aria-label={t("Previous image")} className="absolute top-1/2 left-2 flex size-8 -translate-y-1/2 items-center justify-center rounded-full bg-white/90 shadow">
              <ChevronLeft className="size-4" />
            </button>
            <button type="button" onClick={() => onIndexChange(i + 1)} aria-label={t("Next image")} className="absolute top-1/2 right-2 flex size-8 -translate-y-1/2 items-center justify-center rounded-full bg-white/90 shadow">
              <ChevronRight className="size-4" />
            </button>
            <div className="absolute bottom-2 left-1/2 flex -translate-x-1/2 gap-1" aria-hidden="true">
              {tiles.map((src, k) => (
                <span key={src} className={cn("size-1.5 rounded-full", k === i ? "bg-stone-700" : "bg-stone-400/60")} />
              ))}
            </div>
          </>
        )}
      </div>
      {n > 1 && (
        <div className="no-scrollbar mt-2 flex gap-2 overflow-x-auto" role="group" aria-label={t("Photos")}>
          {tiles.map((src, k) => (
            <button
              key={src}
              type="button"
              onClick={() => onIndexChange(k)}
              aria-label={t("Show photo {n}", { n: k + 1 })}
              aria-pressed={k === i}
              className={cn("h-14 w-16 shrink-0 overflow-hidden rounded-lg border bg-white p-1", k === i ? "border-brand-600 ring-1 ring-brand-600" : "border-stone-200 hover:border-brand-600")}
            >
              <img src={src} alt="" loading="lazy" className="h-full w-full object-contain" />
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
