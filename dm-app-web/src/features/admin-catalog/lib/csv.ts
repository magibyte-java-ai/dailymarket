/*
 * Product CSV import (port of the bulk upload in prototype/js/views/admin.js: COLUMNS, SAMPLE, parseCSV, rowToValues, analyse).
 * One product per row. Required columns: name, category, price, stock. `unit` is "weight" (base_weight_g + options,
 * 50 g steps) or "fixed" (size_label). Lists (tags, cuts, packaging, sauces, image_url) use ";" between values; option
 * names that aren't in the library are skipped and old cut names are mapped to the new ones.
 * Used by the import page (preview) and by the mock API (the real import), so both report the same errors.
 */
import type { Category, OptionGroup } from "@/api/types";
import type { ProductInput } from "../types";
import { buildOptionGroups, buildSizes, compareAtError, slugify, type SizeValues } from "./product";

export const CSV_COLUMNS = [
  "id", "name", "name_zh", "name_ms", "category", "subcategory", "image_url", "unit", "base_weight_g", "options", "size_label",
  "price", "compare_at", "stock", "origin", "storage", "shelf_life", "packing", "tags", "cuts", "is_new", "description", "packaging", "sauces",
] as const;

export const REQUIRED_COLUMNS = ["name", "category", "price", "stock"] as const;
export const MAX_ROWS = 500;

/** "Load sample data": two good rows, a fixed-size row and a row with mistakes, to show what the checks catch. */
export const CSV_SAMPLE = [
  CSV_COLUMNS.join(","),
  'pomfret,"Fresh Pomfret | Ikan Bawal",新鲜鲳鱼,Ikan Bawal Segar,fish,whole-fish,/img/products/golden-pomfret.png,weight,400,12,,22.80,26.50,15,Local coast,Keep chilled 0–4 °C,1 day,Chilled tray,"Wild Caught;Non-GMO","Whole Fish;Fillet;Cutlet;Slice",yes,"Whole pomfret, cleaned on request.",Vacuum Pack,Chilli Sauce',
  "flower-crab,Flower Crab | Ketam Bunga,花蟹,Ketam Bunga,shellfish,crabs,/img/products/crab.png,weight,500,10,,19.90,,8,Sabah,Keep chilled 0–4 °C,1 day,Chilled tray,,,no,Sweet flower crabs for curry or steaming.",
  "kampung-eggs,Kampung Eggs (10 pcs),土鸡蛋（10粒）,Telur Kampung (10 biji),chicken,wings-parts,,fixed,,,10 pcs,8.50,,40,Local farm,Room temperature,10 days,Tray,,,yes,Free-range kampung eggs.",
  "broken-row,Mystery Item,,,meat,,,weight,30,25,,0,,-2,,,,,,,,",
].join("\n");

/** The downloadable template: the header and the first two sample rows. */
export const CSV_TEMPLATE = CSV_SAMPLE.split("\n").slice(0, 3).join("\n");

/** Parses CSV text into rows of cells: quoted fields, "" escapes, commas and new lines inside quotes, CRLF, BOM. Blank rows are dropped. */
export function parseCsv(text: string): string[][] {
  const src = String(text).replace(/^\uFEFF/, "");
  const rows: string[][] = [];
  let row: string[] = [];
  let cell = "";
  let quoted = false;
  for (let i = 0; i < src.length; i++) {
    const ch = src[i];
    if (quoted) {
      if (ch === '"' && src[i + 1] === '"') {
        cell += '"';
        i++;
      } else if (ch === '"') quoted = false;
      else cell += ch;
    } else if (ch === '"') quoted = true;
    else if (ch === ",") {
      row.push(cell);
      cell = "";
    } else if (ch === "\n" || ch === "\r") {
      if (ch === "\r" && src[i + 1] === "\n") i++;
      row.push(cell);
      rows.push(row);
      row = [];
      cell = "";
    } else cell += ch;
  }
  if (cell !== "" || row.length) {
    row.push(cell);
    rows.push(row);
  }
  return rows.filter((r) => r.some((c) => c.trim() !== ""));
}

const escapeCell = (v: unknown) => {
  const s = v == null ? "" : String(v);
  return /[",\n\r]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
};

export function stringifyCsv(rows: unknown[][]): string {
  return rows.map((r) => r.map(escapeCell).join(",")).join("\r\n");
}

export interface CsvContext {
  categories: Category[];
  optionLibrary: OptionGroup[];
  exists: (id: string) => boolean;
  updateExisting: boolean;
}

export interface CsvRowResult {
  line: number;
  id: string;
  name: string;
  /** category label when known, else what the file says */
  category: string;
  price: string;
  stock: string;
  action: "new" | "update";
  errors: string[];
  product: ProductInput | null;
}

export interface CsvAnalysis {
  fatal?: string;
  rows: CsvRowResult[];
}

const list = (s: string | undefined) => String(s ?? "").split(/[;|]/).map((x) => x.trim()).filter(Boolean);
const LEGACY_CUTS: Record<string, string> = { "Fillet Cut": "Fillet", "Half Cut": "Half Fillet", "Full Fish": "Whole Fish" };

function findCategory(categories: Category[], v: string) {
  const s = v.trim().toLowerCase();
  return categories.find((c) => c.id === s || c.label.toLowerCase() === s);
}

/** One CSV record (category already found) → validated product, or the prototype's error messages. */
function buildRow(rec: Record<string, string>, cat: Category, id: string, ctx: CsvContext): { product: ProductInput | null; errors: string[] } {
  const subRaw = (rec.subcategory ?? "").trim().toLowerCase();
  const sub = cat.subcategories.find((s) => s.id === subRaw || s.label.toLowerCase() === subRaw);
  const unit = (rec.unit || "weight").trim().toLowerCase();
  const sizes: SizeValues = {
    mode: unit === "fixed" || unit === "pack" ? "fixed" : "weight",
    baseWeight: rec.base_weight_g ?? "", basePrice: rec.price ?? "", options: rec.options || "20", stock: rec.stock ?? "", tiers: [],
    fixed: [{ label: rec.size_label ?? "", price: rec.price ?? "", stock: rec.stock ?? "" }],
  };
  const e: Record<string, string> = {};
  const name = (rec.name ?? "").trim();
  if (name.length < 3) e.name = "Name is required (3+ characters).";
  if (!sub) e.subcategory = "Choose a subcategory.";
  const built = buildSizes(sizes);
  Object.assign(e, built.errors);
  const cmp = compareAtError(rec.compare_at ?? "", built.variants[0]?.price);
  if (cmp) e.compareAt = cmp;
  if (Object.keys(e).length) return { product: null, errors: Object.values(e).map((m) => m.replace(/^Size 1: /, "")) };
  // cuts / packaging / sauces: labels separated by ";" (old cut names are mapped to the new ones, unknown ones skipped)
  const pick = (gid: string, labels: string[]) => {
    const g = ctx.optionLibrary.find((x) => x.id === gid);
    const out: Record<string, number> = {};
    for (const raw of labels) {
      const c = g?.choices.find((x) => x.label.toLowerCase() === (LEGACY_CUTS[raw] ?? raw).toLowerCase());
      if (c) out[c.label] = c.price;
    }
    return out;
  };
  const specs: Record<string, string> = {};
  if (rec.origin) specs.Origin = rec.origin;
  if (rec.storage) specs.Storage = rec.storage;
  if (rec.shelf_life) specs["Shelf life"] = rec.shelf_life;
  if (rec.packing) specs.Packing = rec.packing;
  const compare = Number(rec.compare_at);
  const i18n: ProductInput["i18n"] = {};
  if (rec.name_zh) i18n.zh = { name: rec.name_zh };
  if (rec.name_ms) i18n.ms = { name: rec.name_ms };
  return {
    errors: [],
    product: {
      id, name, i18n,
      description: rec.description || `${name}, freshly packed by DailyMarket.`,
      category: cat.id, subcategory: sub!.id, tags: list(rec.tags), specs, info: {}, images: list(rec.image_url), cutImages: {},
      weighed: built.weighed, maxOptions: built.maxOptions, variants: built.variants,
      compareAt: rec.compare_at && compare > 0 ? compare : null,
      optionGroups: buildOptionGroups(ctx.optionLibrary, { cutting: pick("cutting", list(rec.cuts)), packaging: pick("packaging", list(rec.packaging)), sauces: pick("sauces", list(rec.sauces)) }),
      isNew: /^(y|yes|true|1)$/i.test((rec.is_new ?? "").trim()),
      status: "active",
    },
  };
}

/** Checks a whole file: fatal problems (empty, missing columns, too many rows) or per-line errors. Lines are 1-based incl. the header. */
export function analyseCsv(text: string, ctx: CsvContext): CsvAnalysis {
  const table = parseCsv(text);
  if (!table.length) return { fatal: "The file is empty.", rows: [] };
  const header = table[0].map((h) => h.trim().toLowerCase());
  const missing = REQUIRED_COLUMNS.filter((c) => !header.includes(c));
  if (missing.length) return { fatal: `Missing required column${missing.length > 1 ? "s" : ""}: ${missing.join(", ")}. Download the template to see the format.`, rows: [] };
  if (table.length > MAX_ROWS + 1) return { fatal: `Up to ${MAX_ROWS} products per upload.`, rows: [] };
  const seen = new Set<string>();
  const rows = table.slice(1).map((cells, i): CsvRowResult => {
    const rec: Record<string, string> = {};
    header.forEach((h, k) => (rec[h] = (cells[k] ?? "").trim()));
    const cat = findCategory(ctx.categories, rec.category ?? "");
    const errors: string[] = [];
    if (!cat) errors.push(`Unknown category “${rec.category ?? ""}”. Use: ${ctx.categories.map((c) => c.id).join(", ")}.`);
    const id = slugify(rec.id || "") || slugify(rec.name || "");
    const exists = !!id && ctx.exists(id);
    if (seen.has(id)) errors.push(`Duplicate ID “${id}” in this file.`);
    seen.add(id);
    if (exists && !ctx.updateExisting) errors.push(`ID “${id}” already exists (tick “update existing” to overwrite).`);
    const built = cat ? buildRow(rec, cat, id, ctx) : { product: null, errors: [] };
    errors.push(...built.errors);
    const unique = [...new Set(errors)];
    return {
      line: i + 2, id, name: rec.name || "(no name)", category: cat ? cat.label : rec.category || "—", price: rec.price ?? "", stock: rec.stock ?? "",
      action: exists ? "update" : "new", errors: unique, product: unique.length ? null : built.product,
    };
  });
  return { rows };
}
