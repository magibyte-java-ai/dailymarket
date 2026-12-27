/* The product editor's form model (prototype views/admin.js valuesFrom / readForm / buildProduct): zod schema and
 * conversions to and from the API. */
import { z } from "zod";
import type { OptionGroup } from "@/api/types";
import { roundRM } from "@/lib/format";
import type { AdminProduct, ProductInput } from "../types";
import { buildSizes, compareAtError, MAX_PHOTOS, MAX_OPTIONS } from "./product";

const isNum = (s: string) => s.trim() !== "" && Number.isFinite(Number(s));

const optionRow = z.object({
  groupId: z.string(),
  choices: z.array(z.object({ label: z.string(), on: z.boolean(), price: z.string() })),
});

const tierRow = z.object({ g: z.string(), price: z.string(), stock: z.string() });
const fixedRow = z.object({ label: z.string(), price: z.string(), stock: z.string() });

/** Error keys from buildSizes → form paths. */
function sizePath(key: string): (string | number)[] {
  const m = /^(tG|tPrice|tStock|fLabel|fPrice|fStock)(\d+)$/.exec(key);
  if (!m) return [key];
  const field = { tG: "g", tPrice: "price", tStock: "stock", fLabel: "label", fPrice: "price", fStock: "stock" }[m[1]] as string;
  return [m[1].startsWith("t") ? "tiers" : "fixed", Number(m[2]), field];
}

export const productFormSchema = z
  .object({
    name: z.string(),
    nameZh: z.string(),
    nameMs: z.string(),
    category: z.string(),
    subcategory: z.string(),
    images: z.array(z.string()).max(MAX_PHOTOS, `Up to ${MAX_PHOTOS} photos.`),
    description: z.string(),
    descZh: z.string(),
    descMs: z.string(),
    mode: z.enum(["weight", "fixed"]),
    baseWeight: z.string(),
    basePrice: z.string(),
    options: z.string(),
    stock: z.string(),
    tiers: z.array(tierRow),
    fixed: z.array(fixedRow).min(1),
    compareAt: z.string(),
    isNew: z.boolean(),
    origin: z.string(),
    storage: z.string(),
    shelfLife: z.string(),
    packing: z.string(),
    tags: z.string(),
    optionRows: z.array(optionRow),
  })
  .superRefine((v, ctx) => {
    const issue = (path: (string | number)[], message: string) => ctx.addIssue({ code: "custom", path, message });
    if (!v.name.trim() || v.name.trim().length < 3) issue(["name"], "Name is required (3+ characters).");
    if (!v.images.length) issue(["images"], "Add at least one product photo.");
    if (!v.category) issue(["category"], "Choose a category.");
    else if (!v.subcategory) issue(["subcategory"], "Choose a subcategory.");
    const sizes = buildSizes(v);
    for (const [k, m] of Object.entries(sizes.errors)) issue(sizePath(k), m);
    const cmp = compareAtError(v.compareAt, sizes.variants[0]?.price);
    if (cmp) issue(["compareAt"], cmp);
    // Option prices: blank = library default, otherwise 0 or more.
    v.optionRows.forEach((g, gi) =>
      g.choices.forEach((c, ci) => {
        if (c.on && c.price.trim() && !(isNum(c.price) && Number(c.price) >= 0)) issue(["optionRows", gi, "choices", ci, "price"], `“${c.label}” price must be 0 or more.`);
      }),
    );
  });

export type ProductFormValues = z.infer<typeof productFormSchema>;

const s = (n: number | null | undefined) => (n == null ? "" : String(n));

/** Option rows in library order; ticks and prices from the product (library default when not offered yet). */
export function optionRows(library: OptionGroup[], productGroups: OptionGroup[] = []): ProductFormValues["optionRows"] {
  return library.map((g) => {
    const mine = productGroups.find((x) => x.id === g.id);
    const labels = [...g.choices.map((c) => c.label), ...(mine?.choices ?? []).map((c) => c.label).filter((l) => !g.choices.some((c) => c.label === l))];
    return {
      groupId: g.id,
      choices: labels.map((label) => {
        const own = mine?.choices.find((c) => c.label === label);
        const def = g.choices.find((c) => c.label === label);
        return { label, on: !!own, price: s(own?.price ?? def?.price ?? 0) };
      }),
    };
  });
}

/** Product → form values. New products start "sold by weight", 500 g, 20 options, in Fish (prototype defaults). */
export function toFormValues(p: AdminProduct | undefined, library: OptionGroup[]): ProductFormValues {
  const base = {
    nameZh: p?.i18n.zh?.name ?? "", nameMs: p?.i18n.ms?.name ?? "", descZh: p?.i18n.zh?.description ?? "", descMs: p?.i18n.ms?.description ?? "",
    origin: p?.specs.Origin ?? "", storage: p?.specs.Storage ?? "", shelfLife: p?.specs["Shelf life"] ?? "", packing: p?.specs.Packing ?? "",
    tags: (p?.tags ?? []).join(", "), optionRows: optionRows(library, p?.optionGroups),
  };
  if (!p) {
    return {
      ...base, name: "", category: "fish", subcategory: "", images: [], description: "", mode: "weight", baseWeight: "500", basePrice: "", options: String(MAX_OPTIONS),
      stock: "", tiers: [], fixed: [{ label: "", price: "", stock: "" }], compareAt: "", isNew: true,
    };
  }
  const v0 = p.variants[0];
  const weight = p.weighed && !!v0?.grams;
  // Weighed products remember the weights that were priced (e.g. 500 g and 1 kg); the rest are in-between steps.
  const points = weight ? (p.weightPoints?.length ? p.weightPoints : [{ g: v0.grams as number, price: v0.price, stock: v0.stock }]) : [];
  return {
    ...base, name: p.name, category: p.category, subcategory: p.subcategory, images: [...p.images], description: p.description,
    mode: weight ? "weight" : "fixed",
    baseWeight: weight ? String(points[0].g) : "500", basePrice: weight ? String(points[0].price) : "", options: weight ? String(p.maxOptions || p.variants.length) : String(MAX_OPTIONS),
    stock: weight ? String(points[0].stock) : "",
    tiers: points.slice(1).map((pt) => ({ g: String(pt.g), price: String(pt.price), stock: String(pt.stock) })),
    fixed: weight || !p.variants.length ? [{ label: "", price: "", stock: "" }] : p.variants.map((x) => ({ label: x.label, price: String(x.price), stock: String(x.stock) })),
    compareAt: s(p.compareAt), isNew: p.isNew,
  };
}

/** Form values → PUT body. Fields the prototype form doesn't edit (emoji, info, cut photos, status) are kept from `product`. */
export function toProductInput(v: ProductFormValues, library: OptionGroup[], product?: AdminProduct): ProductInput {
  const specs: Record<string, string> = {};
  if (v.origin.trim()) specs.Origin = v.origin.trim();
  if (v.storage.trim()) specs.Storage = v.storage.trim();
  if (v.shelfLife.trim()) specs["Shelf life"] = v.shelfLife.trim();
  if (v.packing.trim()) specs.Packing = v.packing.trim();
  const optionGroups: OptionGroup[] = v.optionRows
    .map((row) => {
      const g = library.find((x) => x.id === row.groupId);
      const def = (label: string) => g?.choices.find((c) => c.label === label)?.price ?? 0;
      return g ? { id: g.id, label: g.label, type: g.type, choices: row.choices.filter((c) => c.on).map((c) => ({ label: c.label, price: roundRM(c.price.trim() === "" ? def(c.label) : Number(c.price)) })) } : null;
    })
    .filter((g): g is OptionGroup => !!g && g.choices.length > 0);
  const cuts = optionGroups.find((g) => g.id === "cutting")?.choices.map((c) => c.label) ?? [];
  const sizes = buildSizes(v, product?.variants);
  const i18n: ProductInput["i18n"] = {};
  if (v.nameZh.trim() || v.descZh.trim()) i18n.zh = { name: v.nameZh.trim() || undefined, description: v.descZh.trim() || undefined };
  if (v.nameMs.trim() || v.descMs.trim()) i18n.ms = { name: v.nameMs.trim() || undefined, description: v.descMs.trim() || undefined };
  const compare = Number(v.compareAt);
  return {
    name: v.name.trim(),
    i18n,
    description: v.description.trim(),
    category: v.category,
    subcategory: v.subcategory,
    emoji: product?.emoji,
    tags: v.tags.split(/[,;]/).map((x) => x.trim()).filter(Boolean),
    specs,
    info: product?.info ?? {},
    images: v.images,
    cutImages: Object.fromEntries(Object.entries(product?.cutImages ?? {}).filter(([cut]) => cuts.includes(cut))),
    weighed: sizes.weighed,
    maxOptions: sizes.maxOptions,
    variants: sizes.variants,
    compareAt: v.compareAt.trim() !== "" && compare > 0 ? compare : null,
    optionGroups,
    isNew: v.isNew,
    status: product?.status ?? "active",
  };
}
