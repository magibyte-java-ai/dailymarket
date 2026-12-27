/** Money is MYR with 2 decimals everywhere (API numbers like 18.9 = RM18.90). */
export function formatRM(amount: number | null | undefined, opts: { sign?: boolean } = {}): string {
  if (amount == null || Number.isNaN(amount)) return "–";
  const abs = Math.abs(amount).toFixed(2).replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  const sign = amount < 0 ? "−" : opts.sign && amount > 0 ? "+" : "";
  return `${sign}RM${abs}`;
}

/** Rounds to sen the way the backend does (HALF_UP). */
export function roundRM(n: number): number {
  return Math.round((n + Number.EPSILON) * 100) / 100;
}

const TZ = "Asia/Kuala_Lumpur";

export function formatDate(iso: string | null | undefined, lang = "en"): string {
  if (!iso) return "–";
  return new Intl.DateTimeFormat(locale(lang), { day: "numeric", month: "short", year: "numeric", timeZone: TZ }).format(new Date(iso));
}

export function formatDateTime(iso: string | null | undefined, lang = "en"): string {
  if (!iso) return "–";
  return new Intl.DateTimeFormat(locale(lang), {
    day: "numeric", month: "short", year: "numeric", hour: "numeric", minute: "2-digit", timeZone: TZ,
  }).format(new Date(iso));
}

export function locale(lang: string): string {
  return lang === "zh" ? "zh-MY" : lang === "ms" ? "ms-MY" : "en-MY";
}

/** "50480" → true. Malaysian postcodes are 5 digits. */
export const isPostcode = (s: string) => /^\d{5}$/.test(s.trim());

/** Malaysian mobile: 01x-xxxxxxx(x), with or without +60 / dashes / spaces. */
export const isMyPhone = (s: string) => /^(\+?60|0)1\d{8,9}$/.test(s.replace(/[\s-]/g, ""));

export function weightLabel(grams: number): string {
  return grams >= 1000 ? `${+(grams / 1000).toFixed(2)} kg` : `${grams} g`;
}
