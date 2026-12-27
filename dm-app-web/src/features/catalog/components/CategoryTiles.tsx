import { Link } from "react-router";
import type { Category } from "@/api/types";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";

/** Home page category tiles: Deals first, then every category with its artwork (or emoji). */
export function CategoryTiles({ categories }: { categories: Category[] }) {
  const { t } = useI18n();
  const tiles = [{ id: "deals", label: "Deals", emoji: "🏷️", tint: "from-rose-100 to-orange-100", image: undefined as string | undefined }, ...categories];
  return (
    <nav aria-label={t("Categories")} className="mt-4">
      <ul className="no-scrollbar grid grid-cols-2 gap-2 md:flex md:overflow-x-auto md:scroll-smooth">
        {tiles.map((c) => (
          <li key={c.id} className="md:w-44 md:shrink-0">
            <Link
              to={`/shop?cat=${encodeURIComponent(c.id)}`}
              className={cn("flex items-center justify-between gap-2 rounded-xl bg-gradient-to-br px-3 py-2 transition hover:shadow-md", c.tint || "from-stone-100 to-stone-200")}
            >
              <span className="text-sm leading-tight font-semibold">{t(c.label)}</span>
              {c.image ? (
                <img src={c.image} alt="" loading="lazy" className="size-11 shrink-0 rounded-lg object-cover" />
              ) : (
                <span className="text-3xl" aria-hidden="true">{c.emoji}</span>
              )}
            </Link>
          </li>
        ))}
      </ul>
    </nav>
  );
}

export function CategoryTilesSkeleton() {
  return (
    <div className="mt-4 grid grid-cols-2 gap-2 md:flex" aria-hidden="true">
      {Array.from({ length: 8 }, (_, i) => (
        <div key={i} className="skeleton h-[3.75rem] rounded-xl md:w-44 md:shrink-0" />
      ))}
    </div>
  );
}
