import { useEffect, useId, useRef, useState, type KeyboardEvent } from "react";
import { useLocation, useNavigate, useSearchParams } from "react-router";
import { Search } from "lucide-react";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useSuggestions } from "../api";
import { recentSearches, useRecentSearches } from "../recentSearches";

function useDebounced<T>(value: T, ms: number): T {
  const [v, setV] = useState(value);
  useEffect(() => {
    const id = setTimeout(() => setV(value), ms);
    return () => clearTimeout(id);
  }, [value, ms]);
  return v;
}

interface Option {
  term: string;
  kind: "recent" | "popular" | "term";
}

/** Typed suggestions like the prototype header panel: earliest match first, at most 7. */
export function rankTerms(terms: string[], q: string, max = 7): string[] {
  const v = q.trim().toLowerCase();
  return terms
    .filter((x) => x.toLowerCase().includes(v))
    .map((x, i) => [x, i] as const)
    .sort((a, b) => a[0].toLowerCase().indexOf(v) - b[0].toLowerCase().indexOf(v) || a[1] - b[1])
    .map(([x]) => x)
    .slice(0, max);
}

/**
 * Header search (prototype app.js searchPanel). Focused and empty: Recent (this device) and Popular searches;
 * typing: matching search terms and product names (or what was typed). Keyboard: ↑/↓ to move, Enter to search, Esc to close.
 */
export function SearchBox({ className = "" }: { className?: string }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const [params] = useSearchParams();
  const urlQ = pathname === "/search" ? (params.get("q") ?? "") : "";
  const [q, setQ] = useState(urlQ);
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(-1);
  const listId = useId();
  const inputId = useId();
  const box = useRef<HTMLDivElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const recent = useRecentSearches();
  const debounced = useDebounced(q.trim(), 150);
  const { data } = useSuggestions(debounced, open);

  // keep the box in step with the results page (Back / links)
  useEffect(() => setQ(urlQ), [urlQ]);
  // close on navigation
  useEffect(() => setOpen(false), [pathname, params]);

  const typed = q.trim();
  const hits = typed ? rankTerms(data?.terms ?? [], typed) : [];
  const options: Option[] = typed
    ? (hits.length ? hits : [q]).map((term) => ({ term, kind: "term" as const }))
    : [...recent.map((term) => ({ term, kind: "recent" as const })), ...(data?.popular ?? []).map((term) => ({ term, kind: "popular" as const }))];

  const run = (term: string) => {
    const v = term.trim();
    if (v) recentSearches.add(v);
    setQ(v);
    setOpen(false);
    setActive(-1);
    input.current?.blur();
    navigate(v ? `/search?q=${encodeURIComponent(v)}` : "/search");
  };

  const onKeyDown = (e: KeyboardEvent) => {
    if (e.key === "Escape") {
      setOpen(false);
      setActive(-1);
    } else if (e.key === "ArrowDown") {
      e.preventDefault();
      setOpen(true);
      setActive((i) => Math.min(options.length - 1, i + 1));
    } else if (e.key === "ArrowUp") {
      e.preventDefault();
      setActive((i) => Math.max(-1, i - 1));
    }
  };

  const row = (o: Option) => {
    const i = options.indexOf(o);
    return (
      <li key={`${o.kind}:${o.term}`} id={`${listId}-${i}`} role="option" aria-selected={i === active}>
        <button
          type="button"
          tabIndex={-1}
          onMouseDown={(e) => e.preventDefault()}
          onClick={() => run(o.term)}
          className={cn("flex w-full items-center gap-3 rounded-lg px-3 py-2 text-left text-sm hover:bg-stone-100", i === active && "bg-stone-100")}
        >
          <Search className="size-4 shrink-0 text-stone-500" aria-hidden="true" />
          <span className="truncate">{o.term}</span>
        </button>
      </li>
    );
  };
  const recentOpts = options.filter((o) => o.kind === "recent");
  const popularOpts = options.filter((o) => o.kind === "popular");
  const termOpts = options.filter((o) => o.kind === "term");

  return (
    <div
      ref={box}
      className={cn("relative", className)}
      onBlur={(e) => {
        if (!box.current?.contains(e.relatedTarget as Node | null)) setOpen(false);
      }}
    >
      <form
        role="search"
        onSubmit={(e) => {
          e.preventDefault();
          run(active >= 0 && options[active] ? options[active].term : q);
        }}
      >
        <label htmlFor={inputId} className="sr-only">{t("Search products")}</label>
        <span className="pointer-events-none absolute top-1/2 left-3 -translate-y-1/2 text-stone-400">
          <Search className="size-4" aria-hidden="true" />
        </span>
        <input
          ref={input}
          id={inputId}
          name="q"
          type="search"
          className="w-full rounded-lg bg-stone-100 py-2.5 pr-9 pl-9 text-sm placeholder:text-stone-400 focus:bg-white focus:ring-2 focus:ring-brand-200 focus:outline-none"
          value={q}
          onChange={(e) => {
            setQ(e.target.value);
            setOpen(true);
            setActive(-1);
          }}
          onFocus={() => setOpen(true)}
          onKeyDown={onKeyDown}
          placeholder={t("Search for fish, chicken, veggies...")}
          role="combobox"
          aria-expanded={open && options.length > 0}
          aria-controls={listId}
          aria-autocomplete="list"
          aria-activedescendant={active >= 0 ? `${listId}-${active}` : undefined}
          autoComplete="off"
          enterKeyHint="search"
        />
      </form>

      {open && options.length > 0 && (
        <div className="animate-in fade-in absolute top-12 right-0 left-0 z-50 rounded-xl border border-stone-200 bg-white p-2 shadow-xl">
          <ul id={listId} role="listbox" aria-label={t("Search")} className="max-h-[70vh] overflow-y-auto">
            {termOpts.map(row)}
            {recentOpts.length > 0 && <li role="presentation" className="px-3 pt-2 text-xs font-semibold text-stone-500">{t("Recent")}</li>}
            {recentOpts.map(row)}
            {popularOpts.length > 0 && <li role="presentation" className="px-3 pt-2 text-xs font-semibold text-stone-500">{t("Popular")}</li>}
            {popularOpts.map(row)}
          </ul>
        </div>
      )}
    </div>
  );
}
