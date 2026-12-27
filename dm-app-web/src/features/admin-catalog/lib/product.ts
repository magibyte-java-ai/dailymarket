/*
 * Pure product rules shared by the editor, the CSV importer and the mock API (prototype views/admin.js buildProduct
 * and data.js expandWeights).
 *
 * Sizes come in two modes, like the prototype:
 *  - sold by weight: a starting weight + price + stock, "size options" in 50 g steps (1–20), and optional extra
 *    price points (e.g. 1 kg for a bulk price). The 50 g steps in between are priced smoothly (rounded to 10 sen).
 *  - fixed sizes / packs: up to 20 rows of label + price + stock.
 */
import type { Category, OptionGroup } from "@/api/types";
import { roundRM, weightLabel } from "@/lib/format";
import type { AdminVariant, ProductInput, WeightPoint } from "../types";

/** "Fresh Pomfret | Ikan Bawal" → "fresh-pomfret-ikan-bawal" (max 48 chars), like the prototype. */
export function slugify(s: string, max = 48): string {
  return String(s)
    .toLowerCase()
    .normalize("NFKD")
    .replace(/[^\w\s-]/g, "")
    .trim()
    .replace(/[\s_]+/g, "-")
    .replace(/-+/g, "-")
    .replace(/^-|-$/g, "")
    .slice(0, max);
}

/** Unique id from a label: "fish-balls", "fish-balls-2"… */
export function uniqueId(label: string, taken: (id: string) => boolean, fallback = "item"): string {
  const base = slugify(label, 40) || fallback;
  let id = base;
  for (let n = 2; taken(id); n++) id = `${base}-${n}`;
  return id;
}

export const MAX_PHOTOS = 8;
/** Fixed sizes, and weight price points (incl. the starting weight). */
export const MAX_ROWS = 20;
export const MAX_SIZES = MAX_ROWS;
export const WEIGHT_STEP = 50;
export const MAX_OPTIONS = 20;

const num = (x: string | number | null | undefined) => (x === "" || x == null ? NaN : Number(x));

// ---------------------------------------------------------------- weight expansion (data.js expandWeights)
function rateAt(points: { g: number; rate: number }[], g: number): number {
  if (g <= points[0].g) return points[0].rate;
  const last = points[points.length - 1];
  if (g >= last.g) return last.rate;
  const i = points.findIndex((p) => p.g >= g);
  const a = points[i - 1];
  const b = points[i];
  return a.rate + ((b.rate - a.rate) * (g - a.g)) / (b.g - a.g);
}

/** Stock of the nearest priced weight at or below g (the first one if g is smaller). */
function stockAt(points: WeightPoint[], g: number): number {
  let s = points[0].stock;
  for (const p of points) if (p.g <= g) s = p.stock;
  return s;
}

/**
 * Expands priced weights into `maxOptions` sizes in 50 g steps. Priced weights keep their price and id; the steps in
 * between are priced on a straight line between the per-gram rates, rounded to 10 sen. `variantIds` (grams → id) keeps
 * the size ids of an edited product so items already in carts stay valid.
 */
export function expandWeights(points: WeightPoint[], maxOptions?: number | null, variantIds: Record<number, string> = {}): AdminVariant[] {
  if (!points.length) return [];
  const sorted = [...points].sort((a, b) => a.g - b.g);
  const rated = sorted.map((p) => ({ g: p.g, rate: p.price / p.g }));
  const start = Math.max(WEIGHT_STEP, Math.round(sorted[0].g / WEIGHT_STEP) * WEIGHT_STEP);
  const count = Math.min(MAX_OPTIONS, Math.max(1, Number(maxOptions) || MAX_OPTIONS));
  const out: AdminVariant[] = [];
  for (let i = 0; i < count; i++) {
    const g = start + i * WEIGHT_STEP;
    const exact = sorted.find((p) => p.g === g);
    out.push(
      exact
        ? { id: exact.id || variantIds[g] || `${g}g`, label: weightLabel(g), grams: g, price: exact.price, stock: exact.stock }
        : { id: variantIds[g] || `${g}g`, label: weightLabel(g), grams: g, price: Math.round(rateAt(rated, g) * g * 10) / 10, stock: stockAt(sorted, g) },
    );
  }
  return out;
}

/** Sizes for a product sold by weight from one starting price (CSV rows, quick generation). */
export function weightSizes(opts: { startGrams: number; count: number; startPrice: number; stock: number; existing?: AdminVariant[] }): AdminVariant[] {
  const ids = Object.fromEntries((opts.existing ?? []).filter((v) => v.grams).map((v) => [v.grams as number, v.id]));
  return expandWeights([{ g: opts.startGrams, price: opts.startPrice, stock: opts.stock }], opts.count, ids);
}

// ---------------------------------------------------------------- sizes from the editor's / CSV's values (admin.js buildProduct)
export type SizeMode = "weight" | "fixed";
export interface SizeValues {
  mode: SizeMode;
  baseWeight: string;
  basePrice: string;
  options: string;
  stock: string;
  tiers: { g: string; price: string; stock: string }[];
  fixed: { label: string; price: string; stock: string }[];
}

export interface BuiltSizes {
  weighed: boolean;
  maxOptions: number | null;
  /** weight: the price points; fixed: the sizes */
  variants: AdminVariant[];
  /** form field → message (baseWeight, basePrice, options, stock, tG0, tPrice0, tStock0, fLabel0, fPrice0, fStock0…) */
  errors: Record<string, string>;
}

/**
 * Validates the sizes part of a product and returns the variants to save, with the prototype's messages.
 * `previous` (the product's current sizes) keeps size ids by weight so carts stay valid.
 */
export function buildSizes(v: SizeValues, previous: AdminVariant[] = []): BuiltSizes {
  const e: Record<string, string> = {};
  const variants: AdminVariant[] = [];
  if (v.mode === "weight") {
    const g = num(v.baseWeight);
    const price = num(v.basePrice);
    const stock = num(v.stock);
    const opts = num(v.options);
    if (!(g >= 50 && g <= 10000 && g % 50 === 0)) e.baseWeight = "Starting weight must be 50–10,000 g in 50 g steps.";
    if (!(price > 0)) e.basePrice = "Price must be more than 0.";
    if (!(Number.isInteger(stock) && stock >= 0)) e.stock = "Stock must be a whole number (0 or more).";
    if (!(Number.isInteger(opts) && opts >= 1 && opts <= MAX_OPTIONS)) e.options = "Options must be 1–20.";
    const idFor = (w: number) => previous.find((x) => x.grams === w)?.id ?? `${w}g`;
    if (!Object.keys(e).length) variants.push({ id: idFor(g), label: weightLabel(g), grams: g, price: roundRM(price), stock });
    // Extra price points: heavier weights inside the option range, each with its own price and stock.
    const last = g + (opts - 1) * WEIGHT_STEP;
    const seen = new Set([g]);
    v.tiers.forEach((r, i) => {
      if (r.g === "" && r.price === "" && r.stock === "") return;
      const w = num(r.g);
      const pr = num(r.price);
      const st = num(r.stock);
      const n = i + 2;
      if (!(w > 0 && w % WEIGHT_STEP === 0)) e[`tG${i}`] = `Weight ${n}: use 50 g steps.`;
      else if (!(w > g)) e[`tG${i}`] = `Weight ${n}: must be heavier than the starting weight (${g} g).`;
      else if (w > last) e[`tG${i}`] = `Weight ${n}: the last option is ${weightLabel(last)}. Increase the number of options or lower this weight.`;
      else if (seen.has(w)) e[`tG${i}`] = `Weight ${n}: ${weightLabel(w)} is already listed.`;
      if (!(pr > 0)) e[`tPrice${i}`] = `Weight ${n}: price must be more than 0.`;
      if (!(Number.isInteger(st) && st >= 0)) e[`tStock${i}`] = `Weight ${n}: stock must be a whole number.`;
      seen.add(w);
      if (!Object.keys(e).length) variants.push({ id: idFor(w), label: weightLabel(w), grams: w, price: roundRM(pr), stock: st });
    });
    return { weighed: true, maxOptions: Number.isInteger(opts) ? opts : null, variants, errors: e };
  }
  v.fixed.forEach((r, i) => {
    if (!r.label && !r.price && !r.stock && i > 0) return;
    const price = num(r.price);
    const stock = num(r.stock);
    if (!r.label) e[`fLabel${i}`] = `Size ${i + 1}: label is required.`;
    if (!(price > 0)) e[`fPrice${i}`] = `Size ${i + 1}: price must be more than 0.`;
    if (!(Number.isInteger(stock) && stock >= 0)) e[`fStock${i}`] = `Size ${i + 1}: stock must be a whole number.`;
    variants.push({ id: slugify(r.label) || `size-${i + 1}`, label: r.label, grams: null, price: roundRM(price), stock });
  });
  if (new Set(variants.map((x) => x.id)).size !== variants.length) e.fLabel0 = "Each size needs a different label.";
  return { weighed: false, maxOptions: null, variants, errors: e };
}

/** Compare-at (was-price) check against the first size (prototype message). */
export function compareAtError(compareAt: string, firstPrice: number | undefined): string | undefined {
  if (compareAt.trim() === "") return undefined;
  return num(compareAt) > (firstPrice ?? 0) ? undefined : "Compare-at price must be higher than the first size's price.";
}

/** Turns option-library picks into the product's option groups (library order, per-product prices). */
export function buildOptionGroups(library: OptionGroup[], picked: Record<string, Record<string, number>>): OptionGroup[] {
  return library
    .map((g) => ({
      id: g.id,
      label: g.label,
      type: g.type,
      choices: g.choices.filter((c) => picked[g.id] && c.label in picked[g.id]).map((c) => ({ label: c.label, price: roundRM(Number(picked[g.id][c.label]) || 0) })),
    }))
    .filter((g) => g.choices.length > 0);
}

/**
 * Server-side checks for a product body (the mock API uses the same rules as the editor).
 * Returns field → message; empty when valid.
 */
export function validateProductInput(p: ProductInput, ctx: { categories: Category[]; requirePhoto?: boolean }): Record<string, string> {
  const e: Record<string, string> = {};
  if (!p.name || p.name.trim().length < 3) e.name = "Name is required (3+ characters).";
  if (ctx.requirePhoto && !p.images.length) e.images = "Add at least one product photo.";
  const cat = ctx.categories.find((c) => c.id === p.category);
  if (!cat) e.category = "Choose a category.";
  else if (!cat.subcategories.some((s) => s.id === p.subcategory)) e.subcategory = "Choose a subcategory.";
  if (p.images.length > MAX_PHOTOS) e.images = `Up to ${MAX_PHOTOS} photos.`;
  if (!p.variants.length) e.variants = "Add at least one size.";
  if (p.variants.length > MAX_ROWS) e.variants = `Up to ${MAX_ROWS} sizes.`;
  if (p.weighed) {
    const opts = Number(p.maxOptions ?? MAX_OPTIONS);
    if (!(Number.isInteger(opts) && opts >= 1 && opts <= MAX_OPTIONS)) e.maxOptions = "Options must be 1–20.";
    const sorted = [...p.variants].sort((a, b) => (a.grams ?? 0) - (b.grams ?? 0));
    const start = sorted[0]?.grams ?? 0;
    const last = start + (opts - 1) * WEIGHT_STEP;
    const seen = new Set<number>();
    p.variants.forEach((v, i) => {
      const n = i + 1;
      const g = Number(v.grams);
      if (!(Number.isInteger(g) && g >= 50 && g <= 10000 && g % WEIGHT_STEP === 0)) e[`variants.${i}.grams`] = `Weight ${n}: use 50 g steps (50–10,000 g).`;
      else if (seen.has(g)) e[`variants.${i}.grams`] = `Weight ${n}: ${weightLabel(g)} is already listed.`;
      else if (g > last) e[`variants.${i}.grams`] = `Weight ${n}: the last option is ${weightLabel(last)}. Increase the number of options or lower this weight.`;
      seen.add(g);
      if (!(v.price > 0)) e[`variants.${i}.price`] = `Weight ${n}: price must be more than 0.`;
      if (!(Number.isInteger(v.stock) && v.stock >= 0)) e[`variants.${i}.stock`] = `Weight ${n}: stock must be a whole number.`;
    });
  } else {
    const ids = new Set<string>();
    p.variants.forEach((v, i) => {
      const n = i + 1;
      if (!v.label?.trim()) e[`variants.${i}.label`] = `Size ${n}: label is required.`;
      if (!(v.price > 0)) e[`variants.${i}.price`] = `Size ${n}: price must be more than 0.`;
      if (!(Number.isInteger(v.stock) && v.stock >= 0)) e[`variants.${i}.stock`] = `Size ${n}: stock must be a whole number.`;
      const id = slugify(v.label ?? "") || `size-${n}`;
      if (ids.has(id)) e[`variants.${i}.label`] = "Each size needs a different label.";
      ids.add(id);
    });
  }
  const first = [...p.variants].sort((a, b) => (p.weighed ? (a.grams ?? 0) - (b.grams ?? 0) : 0))[0];
  if (p.compareAt != null && first && !(p.compareAt > first.price)) e.compareAt = "Compare-at price must be higher than the first size's price.";
  for (const g of p.optionGroups) for (const c of g.choices) if (!(c.price >= 0)) e.optionGroups = `“${c.label}” price must be 0 or more.`;
  return e;
}

export const emptyProduct = (): ProductInput => ({
  name: "", i18n: {}, description: "", category: "", subcategory: "", emoji: "🛒", tags: [], specs: {}, info: {},
  images: [], cutImages: {}, weighed: true, maxOptions: MAX_OPTIONS, variants: [], compareAt: null, optionGroups: [], isNew: true, status: "active",
});
