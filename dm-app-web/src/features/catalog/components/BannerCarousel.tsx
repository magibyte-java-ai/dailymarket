import { useEffect, useState, type ReactNode } from "react";
import { Link } from "react-router";
import type { Banner } from "@/api/types";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";

/** Banner colour themes (Admin › Banners), as in the prototype's bannerThemes. */
const BANNER_THEMES: Record<string, { cls: string; light?: boolean }> = {
  teal: { cls: "from-brand-600 to-brand-800 text-white" },
  orange: { cls: "from-deal to-rose-500 text-white" },
  amber: { cls: "from-amber-500 to-orange-600 text-white" },
  navy: { cls: "from-slate-700 to-slate-900 text-white" },
  light: { cls: "from-brand-50 to-emerald-100 text-stone-900", light: true },
};

const INTERVAL_MS = 6000;

/** One banner (also usable as the admin form's live preview). */
export function BannerCard({ banner: b, children }: { banner: Banner; children?: ReactNode }) {
  const { t } = useI18n();
  const theme = BANNER_THEMES[b.theme ?? "teal"] ?? BANNER_THEMES.teal;
  const ctaCls = cn("btn mt-4", theme.light ? "btn-primary" : "bg-white text-stone-900 hover:bg-stone-100");
  const external = /^https?:\/\//.test(b.href ?? "");
  return (
    <div className={cn("relative overflow-hidden rounded-2xl bg-gradient-to-r", theme.cls)}>
      <div className="flex min-h-[9.5rem] items-center justify-between gap-4 p-6 md:min-h-[12rem] md:p-10">
        <div className="max-w-md">
          <p className="text-xl font-extrabold md:text-3xl">{t(b.title)}</p>
          {b.text && <p className={cn("mt-1 text-sm md:text-base", theme.light ? "text-stone-700" : "text-white/90")}>{t(b.text)}</p>}
          {b.cta && b.href && (external ? (
            <a href={b.href} className={ctaCls} target="_blank" rel="noopener noreferrer">{t(b.cta)}</a>
          ) : (
            <Link to={b.href.startsWith("/") ? b.href : `/${b.href}`} className={ctaCls}>{t(b.cta)}</Link>
          ))}
        </div>
        {b.image && (
          <div className="hidden h-36 w-56 shrink-0 md:block" aria-hidden="true">
            <img src={b.image} alt="" className="h-full w-full object-contain drop-shadow-xl" />
          </div>
        )}
      </div>
      {children}
    </div>
  );
}

/** Home page slider: rotates every 6 s, pauses while hovered or focused. */
export function BannerCarousel({ banners }: { banners: Banner[] }) {
  const { t } = useI18n();
  const [index, setIndex] = useState(0);
  const [paused, setPaused] = useState(false);
  const count = banners.length;

  useEffect(() => {
    if (count < 2 || paused) return;
    const id = setInterval(() => setIndex((i) => (i + 1) % count), INTERVAL_MS);
    return () => clearInterval(id);
  }, [count, paused]);

  if (!count) return null;
  const current = banners[index % count];
  return (
    <section
      aria-roledescription="carousel"
      aria-label={t("Promotions")}
      onMouseEnter={() => setPaused(true)}
      onMouseLeave={() => setPaused(false)}
      onFocusCapture={() => setPaused(true)}
      onBlurCapture={() => setPaused(false)}
    >
      <div aria-live={paused ? "polite" : "off"} key={current.id} className="animate-in fade-in">
        <BannerCard banner={current}>
          {count > 1 && (
            <div className="absolute bottom-3 left-1/2 flex -translate-x-1/2 gap-1.5">
              {banners.map((b, i) => (
                <button
                  key={b.id}
                  type="button"
                  onClick={() => setIndex(i)}
                  aria-label={t("Show banner {n}", { n: i + 1 })}
                  aria-current={i === index % count}
                  className={cn("h-1.5 rounded-full bg-current", i === index % count ? "w-5" : "w-1.5 opacity-50")}
                />
              ))}
            </div>
          )}
        </BannerCard>
      </div>
    </section>
  );
}

export function BannerSkeleton() {
  return <div className="skeleton h-[9.5rem] rounded-2xl md:h-[12rem]" aria-hidden="true" />;
}
