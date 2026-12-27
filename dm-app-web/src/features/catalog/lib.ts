/*
 * Pure catalogue logic shared by the pages and the mock API (sorting, discounts, weighed prices, option prices,
 * search matching). Mirrors prototype/js/ui.js, views/catalog.js and data.js.
 */
import type { OptionGroup, Product, ProductSummary, Variant } from "@/api/types";
import { roundRM } from "@/lib/format";
import type { AutoPromotion } from "./types";

// ---------------------------------------------------------------- sorting
export type SortId = "best" | "discount" | "latest" | "price-desc" | "price-asc";

/** Sort menu, in the prototype's order. */
export const SORTS: { id: SortId; label: string }[] = [
  { id: "best", label: "Best Match" },
  { id: "discount", label: "Discount" },
  { id: "latest", label: "Latest Arrival" },
  { id: "price-desc", label: "Price High to Low" },
  { id: "price-asc", label: "Price Low to High" },
];

export const isSortId = (s: string | null | undefined): s is SortId => SORTS.some((x) => x.id === s);

/** % off from the compare-at price, rounded like the prototype ("-12%"). 0 when there is no deal. */
export function discountPct(price: number, compareAt?: number | null): number {
  if (!compareAt || compareAt <= price) return 0;
  return Math.round(((compareAt - price) / compareAt) * 100);
}

type Sortable = Pick<ProductSummary, "price" | "compareAt" | "isNew" | "reviewCount">;

const comparators: Record<SortId, (a: Sortable, b: Sortable) => number> = {
  best: (a, b) => (b.reviewCount ?? 0) - (a.reviewCount ?? 0),
  discount: (a, b) => discountPct(b.price, b.compareAt) - discountPct(a.price, a.compareAt),
  latest: (a, b) => (b.isNew ? 1 : 0) - (a.isNew ? 1 : 0),
  "price-desc": (a, b) => b.price - a.price,
  "price-asc": (a, b) => a.price - b.price,
};

/** Stable sort (ties keep catalogue order). Returns a new array. */
export function sortProducts<T extends Sortable>(list: T[], sort: SortId = "best"): T[] {
  const cmp = comparators[sort] ?? comparators.best;
  return list.map((p, i) => [p, i] as const).sort((x, y) => cmp(x[0], y[0]) || x[1] - y[1]).map(([p]) => p);
}

// ---------------------------------------------------------------- weighed products
/** RM per 100 g for a weighed size (null when the size isn't sold by weight). */
export function pricePer100g(price: number, grams?: number | null): number | null {
  if (!grams) return null;
  return roundRM((price / grams) * 100);
}

/** "500 g" → "500g", "1 kg" → "1kg" (size chips). */
export const compactSize = (label: string) => label.replace(/ (k?g)\b/, "$1");

/** "Was" price for any size, scaled from the compare-at price of the product's first size (prototype wasPrice). */
export function wasPrice(product: Pick<Product, "compareAt" | "variants">, v: Variant): number | null {
  const base = product.variants[0]?.price;
  if (!product.compareAt || !base) return null;
  return roundRM((v.price * product.compareAt) / base);
}

/**
 * Can this size be bought? A missing stock count means "unknown" (the live API sends null while inventory is
 * unavailable): the size stays buyable, and checkout's stock reservation is the real check.
 */
export const canBuy = (v: Pick<Variant, "stock"> | undefined): boolean => !!v && (v.stock == null || v.stock > 0);

export const firstInStock = (p: Pick<Product, "variants">): Variant | undefined => p.variants.find(canBuy);

/** Most a shopper can add of one size (prototype: 1–10, capped by stock). */
export const maxQty = (v: Variant | undefined) => Math.max(1, Math.min(10, v?.stock ?? 10));

// ---------------------------------------------------------------- options
/** Price of one choice in a product's option groups (0 if unknown). */
export function optionPrice(groups: OptionGroup[], label: string): number {
  for (const g of groups) {
    const c = g.choices.find((x) => x.label === label);
    if (c) return c.price || 0;
  }
  return 0;
}

/** Extra cost per unit for a cut + add-ons. */
export function optionsExtra(groups: OptionGroup[], cut: string | null | undefined, addons: string[] = []): number {
  return roundRM((cut ? optionPrice(groups, cut) : 0) + addons.reduce((s, a) => s + optionPrice(groups, a), 0));
}

/** What the shopper picked on the product page. Cutting Type is `cut`; every other group goes in `addons`. */
export interface Selection {
  variantId: string;
  cut: string;
  addons: string[];
  qty: number;
}

/** Default picks: first size in stock, first cut, first choice of every other "choose one" group. */
export function initialSelection(p: Pick<Product, "variants" | "optionGroups">): Selection {
  const v = firstInStock(p) ?? p.variants[0];
  const cutting = p.optionGroups.find((g) => g.id === "cutting");
  const addons = p.optionGroups.filter((g) => g.type === "single" && g.id !== "cutting" && g.choices.length).map((g) => g.choices[0].label);
  return { variantId: v?.id ?? "", cut: cutting?.choices[0]?.label ?? "", addons, qty: 1 };
}

/** Picks a choice: single groups replace the group's other choice, multi groups toggle. */
export function pickOption(sel: Selection, group: OptionGroup, label: string): Selection {
  if (group.id === "cutting") return { ...sel, cut: label };
  if (group.type === "single") {
    const others = group.choices.map((c) => c.label);
    return { ...sel, addons: [...sel.addons.filter((a) => !others.includes(a)), label] };
  }
  return { ...sel, addons: sel.addons.includes(label) ? sel.addons.filter((a) => a !== label) : [...sel.addons, label] };
}

export const isPicked = (sel: Selection, group: OptionGroup, label: string) => (group.id === "cutting" ? sel.cut === label : sel.addons.includes(label));

/** Size price + options, per item and for the chosen quantity. */
export function selectionPrice(p: Pick<Product, "variants" | "optionGroups">, sel: Selection) {
  const v = p.variants.find((x) => x.id === sel.variantId) ?? p.variants[0];
  const extra = optionsExtra(p.optionGroups, sel.cut, sel.addons);
  const unit = roundRM((v?.price ?? 0) + extra);
  return { variant: v, extra, unit, total: roundRM(unit * sel.qty) };
}

// ---------------------------------------------------------------- automatic promotions
/** The automatic promotion that applies to a product (by product id or category), if any. */
export function promotionFor(promos: AutoPromotion[] | undefined, p: Pick<ProductSummary, "id" | "category">): AutoPromotion | undefined {
  return (promos ?? []).find((x) => x.productIds.includes(p.id) || (x.productIds.length === 0 && (x.categories.includes(p.category) || x.category === p.category)));
}

/** Card badge text, as in the prototype's promoBadge: "-15% Flash", "Buy 2 get 1"; other promotions get no badge (""). */
export function promoBadgeText(pr: AutoPromotion): string {
  if (pr.type === "percent") return `-${pr.value}% Flash`;
  if (pr.type === "bxgy" || pr.type === "bogo") return `Buy ${pr.buy ?? 1} get ${pr.get ?? 1}`;
  return "";
}

/** Product photos plus any cut photos (Cutlet, Slice…), de-duplicated. */
export const galleryImages = (p: Pick<Product, "images" | "cutImages">) => [...new Set([...(p.images ?? []), ...Object.values(p.cutImages ?? {})])].filter(Boolean);

// ---------------------------------------------------------------- search
/** Every word must appear (a trailing plural "s" is optional), or the whole phrase does. Prototype searchProducts. */
export function matchesQuery(haystack: string, q: string): boolean {
  const hay = haystack.toLowerCase();
  const query = q.trim().toLowerCase();
  if (!query) return false;
  const words = query.split(/\s+/).filter(Boolean);
  return words.every((w) => hay.includes(w) || (w.endsWith("s") && hay.includes(w.slice(0, -1)))) || (query.length > 1 && hay.includes(query));
}

/** "Wild Grouper | Kerapu Liar" → "Wild Grouper". */
export const shortName = (name: string) => name.split("|")[0].trim();
