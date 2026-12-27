import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { languageStore } from "@/api/session";
import type { Lang } from "@/api/types";
import dictionary from "./dictionary.json";

/*
 * UI strings are keyed by their English text, like the prototype: t("Add to cart").
 * zh / ms come from the prototype's dictionaries (dictionary.json) plus strings that features register
 * with registerStrings(). Missing translations fall back to English. Templates: t("{x} to go", { x: "RM5" }).
 * Product names and descriptions come translated from the API (Accept-Language), not from here.
 */
type Dict = Record<string, string>;
const DICT: Record<Lang, Dict> = { en: {}, zh: { ...dictionary.zh }, ms: { ...dictionary.ms } };

export function registerStrings(more: { zh?: Dict; ms?: Dict }) {
  Object.assign(DICT.zh, more.zh ?? {});
  Object.assign(DICT.ms, more.ms ?? {});
}

export const LANGUAGES: { id: Lang; label: string; flag: string }[] = [
  { id: "en", label: "ENG", flag: "🇬🇧" },
  { id: "zh", label: "中文", flag: "🇨🇳" },
  { id: "ms", label: "BM", flag: "🇲🇾" },
];

export function translate(lang: Lang, key: string, vars?: Record<string, string | number>): string {
  const text = DICT[lang]?.[key] ?? key;
  return vars ? text.replace(/\{(\w+)\}/g, (_, k: string) => String(vars[k] ?? `{${k}}`)) : text;
}

interface I18nValue {
  lang: Lang;
  setLang: (l: Lang) => void;
  t: (key: string, vars?: Record<string, string | number>) => string;
}

const I18nContext = createContext<I18nValue | null>(null);

export function I18nProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [lang, setLangState] = useState<Lang>(() => (["en", "zh", "ms"].includes(languageStore.get()) ? (languageStore.get() as Lang) : "en"));

  const setLang = useCallback(
    (l: Lang) => {
      languageStore.set(l);
      setLangState(l);
      document.documentElement.lang = l === "zh" ? "zh-Hans" : l;
      // names, descriptions and messages come back translated: refetch everything
      void queryClient.invalidateQueries();
    },
    [queryClient],
  );

  const value = useMemo<I18nValue>(() => ({ lang, setLang, t: (key, vars) => translate(lang, key, vars) }), [lang, setLang]);
  return <I18nContext.Provider value={value}>{children}</I18nContext.Provider>;
}

export function useI18n(): I18nValue {
  const ctx = useContext(I18nContext);
  if (!ctx) throw new Error("useI18n must be used inside <I18nProvider>");
  return ctx;
}
