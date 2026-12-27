import { useEffect, useRef, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";
import { Search, X } from "lucide-react";
import { ErrorState } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { useProducts, useSearchResults, useSuggestions } from "../api";
import { ProductGrid, ProductGridSkeleton } from "../components/ProductCard";
import { ProductFeed } from "../components/ProductFeed";
import { SortMenu } from "../components/SortMenu";
import { isSortId, type SortId } from "../lib";
import { recentSearches, useRecentSearches } from "../recentSearches";
import { useTitle } from "../useTitle";

/**
 * /search?q= (prototype catalog.js DM.views.search). No query: a search box with Recent / Popular searches that turn
 * into suggestions as you type (the mobile search tab). With a query: "Result for …" and the results (the search box
 * stays on top on phones), or "We could not find anything for …" with popular items.
 */
export default function SearchPage() {
  const { t } = useI18n();
  const [params, setParams] = useSearchParams();
  const q = (params.get("q") ?? "").trim();
  const sortParam = params.get("sort");
  const sort: SortId = isSortId(sortParam) ? sortParam : "best";
  const results = useSearchResults(q, sort, 10);
  const total = results.data?.pages[0]?.meta.total ?? 0;
  const noResults = !!q && results.isSuccess && total === 0;
  const popular = useProducts({ sort: "best", inStock: true, pageSize: 5 }, { enabled: noResults });
  useTitle(q ? `${t("Search")}: ${q}` : t("Search"));

  useEffect(() => {
    if (q) recentSearches.add(q);
  }, [q]);

  if (!q) {
    return (
      <div className="mx-auto max-w-2xl px-4 py-5">
        <h1 className="sr-only">{t("Search")}</h1>
        <SearchPageBox key="start" initial="" withSuggestions />
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-6xl px-4 py-5">
      <div className="md:hidden">
        <SearchPageBox key={q} initial={q} />
      </div>
      {results.isPending ? (
        <div className="mt-4 md:mt-0"><ProductGridSkeleton /></div>
      ) : results.isError ? (
        <ErrorState error={results.error} onRetry={() => results.refetch()} />
      ) : noResults ? (
        <div className="mt-6 md:mt-2">
          <h1 className="text-xl font-bold">{t("We could not find anything for “{q}”.", { q })}</h1>
          <p className="mt-6 text-sm text-stone-600">{t("These popular items might interest you.")}</p>
          <div className="mt-3">{popular.isPending ? <ProductGridSkeleton count={5} /> : <ProductGrid products={popular.data?.items ?? []} />}</div>
        </div>
      ) : (
        <>
          <div className="mt-4 flex flex-wrap items-center justify-between gap-2 md:mt-0">
            <h1 className="text-sm text-stone-600">
              {t("Result for")} <strong className="text-stone-900">{q}</strong>
            </h1>
            <SortMenu
              value={sort}
              onChange={(s) => {
                const next = new URLSearchParams(params);
                if (s === "best") next.delete("sort");
                else next.set("sort", s);
                setParams(next, { replace: true });
              }}
            />
          </div>
          <div className="mt-4"><ProductFeed query={results} /></div>
        </>
      )}
    </div>
  );
}

/** The page's own search box; on the empty page it shows Recent / Popular, then suggestions as you type. */
function SearchPageBox({ initial, withSuggestions = false }: { initial: string; withSuggestions?: boolean }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const [value, setValue] = useState(initial);
  const input = useRef<HTMLInputElement>(null);
  const run = (term: string) => {
    const v = term.trim();
    if (v) recentSearches.add(v);
    navigate(v ? `/search?q=${encodeURIComponent(v)}` : "/search");
  };
  useEffect(() => {
    if (withSuggestions) input.current?.focus();
  }, [withSuggestions]);

  return (
    <>
      <form
        role="search"
        className="flex items-center gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          run(value);
        }}
      >
        <div className="relative flex-1">
          <span className="pointer-events-none absolute top-1/2 left-3 -translate-y-1/2 text-stone-400">
            <Search className="size-4" aria-hidden="true" />
          </span>
          <input
            ref={input}
            name="q"
            type="search"
            value={value}
            onChange={(e) => setValue(e.target.value)}
            autoComplete="off"
            enterKeyHint="search"
            aria-label={t("Search products")}
            placeholder={t("Search for fish, chicken, veggies...")}
            className="w-full rounded-lg bg-stone-100 py-2.5 pr-3 pl-9 text-sm focus:bg-white focus:ring-2 focus:ring-brand-200 focus:outline-none"
          />
        </div>
        {initial && (
          <Link to="/search" aria-label={t("Clear search")} className="flex size-9 items-center justify-center rounded-full text-stone-500 hover:bg-stone-100">
            <X className="size-4" />
          </Link>
        )}
      </form>
      {withSuggestions && <SuggestionList value={value} onPick={run} />}
    </>
  );
}

function SuggestionList({ value, onPick }: { value: string; onPick: (term: string) => void }) {
  const { t } = useI18n();
  const recent = useRecentSearches();
  const v = value.trim();
  const { data } = useSuggestions(v);
  const row = (term: string) => (
    <li key={term}>
      <button type="button" onClick={() => onPick(term)} className="flex w-full items-center gap-3 border-b border-stone-100 px-1 py-3 text-left text-sm">
        <Search className="size-4 text-stone-400" aria-hidden="true" />
        {term}
      </button>
    </li>
  );
  if (v) {
    const hits = (data?.terms ?? []).slice(0, 8);
    return <ul className="mt-2">{(hits.length ? hits : [value]).map(row)}</ul>;
  }
  return (
    <>
      {recent.length > 0 && (
        <>
          <p className="mt-4 text-xs font-semibold text-stone-500">{t("Recent")}</p>
          <ul>{recent.map(row)}</ul>
        </>
      )}
      <p className="mt-4 text-xs font-semibold text-stone-500">{t("Popular")}</p>
      <ul>{(data?.popular ?? []).map(row)}</ul>
    </>
  );
}
