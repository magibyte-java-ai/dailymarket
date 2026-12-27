/* Mock handlers: admin.products.* (incl. bulk, import), admin.media.upload, admin.categories.*, admin.subcategories.*, admin.options.*, admin.inventory.*. */
import type { RequestHandler } from "msw";
import type { Category, Lang, OptionGroup } from "@/api/types";
import { analyseCsv } from "@/features/admin-catalog/lib/csv";
import { expandWeights, uniqueId, slugify, validateProductInput } from "@/features/admin-catalog/lib/product";
import type {
  AdminProduct, AdminProductRow, BulkAction, BulkResult, CategoryInput, ImportRequest, ImportResult, InventoryRow, InventoryUpdate,
  InventoryUpdateResult, MediaUpload, ProductInput, ProductSource, ProductStatus, WeightPoint,
} from "@/features/admin-catalog/types";
import catalogSeed from "../seed/catalog.json";
import { nextId, nowIso, persist } from "../db";
import { body, conflict, created, invalid, noContent, notFound, ok, paged, problem, query, requireAdmin, route, rule } from "../http";
import { categories, optionLibrary, productName, products, toProduct, type MockUser, type SeedProduct } from "../shared";
import { carts } from "../shared-commerce";
import { recordAudit } from "./admin-people";
import { runningPromotions } from "./promotions";
import { sendStockAlerts, stockAlertSubscribers } from "./stock";

// ---------------------------------------------------------------- audit (area D's log)
/** Records an admin write in the audit log (admin.audit.list). */
export function audit(staff: MockUser, action: string, detail: string) {
  recordAudit({ staff, action, detail, entityType: "catalog" });
}

// ---------------------------------------------------------------- products
/** Catalogue records also carry the prototype's weight data (seed weightPoints) and an "edited by admin" mark. */
type CatalogRecord = SeedProduct & { weightPoints?: WeightPoint[]; maxOptions?: number; edited?: boolean; updatedAt?: string };
const asRecord = (p: SeedProduct) => p as CatalogRecord;

const BUILT_IN = new Set((catalogSeed as unknown as { builtInProductIds?: string[] }).builtInProductIds ?? []);
const isBuiltIn = (id: string) => BUILT_IN.has(id);
const sourceOf = (p: SeedProduct): ProductSource => (!isBuiltIn(p.id) ? "added" : asRecord(p).edited ? "edited" : "demo");
const isWeighed = (p: SeedProduct) => p.variants.some((v) => !!v.grams);
const totalStock = (p: SeedProduct) => {
  const vs = p.variants.filter((v) => v.active !== false);
  return isWeighed(p) ? Math.max(0, ...vs.map((v) => v.stock ?? 0)) : vs.reduce((s, v) => s + (v.stock ?? 0), 0);
};
/** Stock of a product as Admin › Inventory shows it (prototype stockOf: the biggest size's stock). */
const stockOf = (p: SeedProduct) => Math.max(0, ...p.variants.map((v) => v.stock ?? 0));
const onPromotion = (p: SeedProduct) => runningPromotions().some((x) => x.products.includes(p.id) || x.categories.includes(p.category));

function toRow(p: SeedProduct): AdminProductRow {
  const prices = p.variants.map((v) => v.price);
  return {
    id: p.id, name: p.name, category: p.category, subcategory: p.subcategory, image: p.images?.[0] ?? null, emoji: p.emoji,
    price: Math.min(...prices), priceMax: Math.max(...prices), compareAt: p.compareAt ?? null, variants: p.variants.length,
    stock: totalStock(p), soldByWeight: isWeighed(p), status: p.status ?? "active", isNew: !!p.isNew,
    hasOptions: (p.optionGroups?.length ?? 0) > 0, hasPhoto: (p.images?.length ?? 0) > 0, onPromotion: onPromotion(p), builtIn: isBuiltIn(p.id),
    source: sourceOf(p), createdAt: p.createdAt,
  };
}

/** The priced weights of a weighed product (seed weightPoints, else its first size). */
function weightPointsOf(p: SeedProduct): WeightPoint[] | undefined {
  if (!isWeighed(p)) return undefined;
  const own = asRecord(p).weightPoints;
  const pts = own?.length ? own : [{ g: p.variants[0].grams as number, price: p.variants[0].price, stock: p.variants[0].stock ?? 0 }];
  return pts.map((pt) => ({ ...pt, id: p.variants.find((v) => v.grams === pt.g)?.id ?? `${pt.g}g` }));
}

function toAdminProduct(p: SeedProduct): AdminProduct {
  const i18n: AdminProduct["i18n"] = {};
  for (const l of ["zh", "ms"] as const) {
    const name = productName(p, l);
    const description = toProduct(p, l).description;
    const own = p.i18n?.[l];
    i18n[l] = { name: own?.name ?? (name !== p.name ? name : ""), description: own?.description ?? (description !== p.description ? (description ?? "") : "") };
  }
  const weighed = isWeighed(p);
  return {
    id: p.id, name: p.name, i18n, description: p.description ?? "", category: p.category, subcategory: p.subcategory ?? "", emoji: p.emoji,
    tags: p.tags ?? [], specs: p.specs ?? {}, info: p.info ?? {}, images: p.images ?? [], cutImages: p.cutImages ?? {},
    weighed, maxOptions: weighed ? p.variants.length : null, weightPoints: weightPointsOf(p),
    variants: p.variants.map((v) => ({ id: v.id, label: v.label, grams: v.grams ?? null, price: v.price, compareAt: v.compareAt ?? null, stock: v.stock ?? 0, active: v.active !== false })),
    compareAt: p.compareAt ?? null, optionGroups: p.optionGroups ?? [], isNew: !!p.isNew, status: p.status ?? "active",
    builtIn: isBuiltIn(p.id), source: sourceOf(p), createdAt: p.createdAt, updatedAt: asRecord(p).updatedAt,
  };
}

const clean = (o: Record<string, string | undefined>) => Object.fromEntries(Object.entries(o).filter(([, v]) => v != null && String(v).trim() !== "").map(([k, v]) => [k, String(v).trim()]));

/** Writes a validated input over an existing record (keeps ratings, vendor, created date). Weighed products are expanded into 50 g steps. */
function applyInput(id: string, input: ProductInput, prev?: SeedProduct): CatalogRecord {
  const i18n: SeedProduct["i18n"] = {};
  for (const l of ["zh", "ms"] as const) {
    const t = input.i18n?.[l];
    if (t?.name?.trim() || t?.description?.trim()) i18n[l] = { name: t.name?.trim() || undefined, description: t.description?.trim() || undefined };
  }
  let variants: SeedProduct["variants"];
  let weightPoints: WeightPoint[] | undefined;
  if (input.weighed) {
    // Keep the size ids by weight so items already in carts stay valid.
    const ids = Object.fromEntries((prev?.variants ?? []).filter((v) => v.grams).map((v) => [v.grams as number, v.id]));
    weightPoints = [...input.variants].sort((a, b) => (a.grams ?? 0) - (b.grams ?? 0)).map((v) => ({ g: v.grams as number, price: Math.round(v.price * 100) / 100, stock: v.stock }));
    const pointIds = Object.fromEntries(input.variants.map((v) => [v.grams as number, v.id || ids[v.grams as number]]));
    variants = expandWeights(weightPoints.map((pt) => ({ ...pt, id: pointIds[pt.g] })), input.maxOptions, ids).map((v) => ({ id: v.id, label: v.label, grams: v.grams as number, price: v.price, stock: v.stock }));
  } else {
    const usedIds = new Set<string>();
    variants = input.variants.map((v, i) => {
      let vid = (slugify(v.label) || v.id || `size-${i + 1}`).trim();
      while (usedIds.has(vid)) vid = `${vid}-${i + 1}`;
      usedIds.add(vid);
      return { id: vid, label: v.label.trim(), price: Math.round(v.price * 100) / 100, stock: v.stock, ...(v.compareAt ? { compareAt: v.compareAt } : {}), ...(v.active === false ? { active: false } : {}) };
    });
  }
  const first = variants.find((v) => v.grams);
  const next: CatalogRecord = {
    ...(prev ?? {}),
    id, name: input.name.trim(), category: input.category, subcategory: input.subcategory, emoji: input.emoji || prev?.emoji || categories().find((c) => c.id === input.category)?.emoji || "🛒",
    tint: prev?.tint ?? categories().find((c) => c.id === input.category)?.tint,
    description: input.description?.trim() || `${input.name.trim()}, freshly packed by DailyMarket.`,
    specs: clean(input.specs ?? {}), info: clean(input.info ?? {}), images: input.images, cutImages: input.cutImages ?? {},
    tags: (input.tags ?? []).map((t) => t.trim()).filter(Boolean), variants, compareAt: input.compareAt || null,
    optionGroups: input.optionGroups ?? [], isNew: !!input.isNew, status: input.status ?? prev?.status ?? "active", i18n,
    pricePerKg: first?.grams ? Math.round((first.price / first.grams) * 1000 * 100) / 100 : undefined,
    createdAt: prev?.createdAt ?? nowIso(),
    vendorId: prev?.vendorId ?? "v-daily",
  };
  next.weightPoints = weightPoints;
  next.maxOptions = input.weighed ? variants.length : undefined;
  if (prev) {
    next.updatedAt = nowIso();
    next.edited = true;
  }
  return next;
}

function matches(p: SeedProduct, q: string) {
  const hay = [p.id, p.name, productName(p, "zh"), productName(p, "ms"), ...(p.tags ?? [])].join(" ").toLowerCase();
  return q.toLowerCase().split(/\s+/).filter(Boolean).every((w) => hay.includes(w));
}

const LOW_DEFAULT = 10;
const lowThreshold = (request: Request) => {
  const n = Number(query(request).get("lowThreshold"));
  return Number.isInteger(n) && n >= 0 && query(request).get("lowThreshold") !== null ? n : LOW_DEFAULT;
};

function sortBy<T>(list: T[], sort: string | null, keys: Record<string, (x: T) => string | number>): T[] {
  const [field, dir] = (sort ?? "").split(",");
  const key = keys[field];
  if (!key) return list;
  const m = dir === "desc" ? -1 : 1;
  return [...list].sort((a, b) => {
    const x = key(a);
    const y = key(b);
    return (typeof x === "number" && typeof y === "number" ? x - y : String(x).localeCompare(String(y))) * m;
  });
}

function removeFromCarts(productId: string) {
  for (const c of carts()) c.lines = c.lines.filter((l) => l.productId !== productId);
}

// ---------------------------------------------------------------- categories
function categoryWithCounts(c: Category): Category & { productCount: number } {
  const all = products();
  return {
    ...c,
    productCount: all.filter((p) => p.category === c.id).length,
    subcategories: c.subcategories.map((s) => ({ ...s, productCount: all.filter((p) => p.category === c.id && p.subcategory === s.id).length })),
  };
}

const optionUsage = (gid: string, label?: string) =>
  products().filter((p) => (p.optionGroups ?? []).some((g) => g.id === gid && (label == null || g.choices.some((c) => c.label === label)))).length;

// ---------------------------------------------------------------- media
async function toDataUrl(file: File): Promise<string> {
  const bytes = new Uint8Array(await file.arrayBuffer());
  let bin = "";
  for (let i = 0; i < bytes.length; i += 0x8000) bin += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  return `data:${file.type};base64,${btoa(bin)}`;
}

export const handlers: RequestHandler[] = [
  // ---------------- products
  route("admin.products.list", ({ request }) => {
    requireAdmin(request, "catalog");
    const q = query(request);
    const ids = q.getAll("ids").flatMap((x) => x.split(",")).filter(Boolean);
    if (q.get("detail") === "true" || q.get("detail") === "1") {
      const list = ids.length ? ids.map((id) => products().find((p) => p.id === id)).filter((p): p is SeedProduct => !!p) : products();
      return paged(request, list.map(toAdminProduct));
    }
    const low = lowThreshold(request);
    let list = products();
    const text = (q.get("q") ?? "").trim();
    if (text) list = list.filter((p) => matches(p, text));
    const cat = q.get("category");
    if (cat) list = list.filter((p) => p.category === cat);
    const sub = q.get("subcategory");
    if (cat && sub) list = list.filter((p) => p.subcategory === sub);
    const status = q.get("status");
    if (status) list = list.filter((p) => (p.status ?? "active") === status);
    const stock = q.get("stock");
    if (stock === "in") list = list.filter((p) => totalStock(p) > 0);
    if (stock === "low") list = list.filter((p) => stockOf(p) > 0 && stockOf(p) <= low);
    if (stock === "out") list = list.filter((p) => totalStock(p) === 0);
    const source = q.get("source");
    if (source) list = list.filter((p) => sourceOf(p) === source);
    const flag = q.get("flag");
    if (flag === "deal") list = list.filter((p) => !!p.compareAt);
    if (flag === "new") list = list.filter((p) => !!p.isNew);
    if (flag === "nophoto") list = list.filter((p) => !(p.images ?? []).length);
    if (flag === "options") list = list.filter((p) => (p.optionGroups ?? []).length > 0);
    if (flag === "promo") list = list.filter(onPromotion);
    // sort: name,asc | price,asc | price,desc | stock,asc | added,asc (added by admin first)
    const rows = sortBy(list.map(toRow), q.get("sort") ?? "name,asc", {
      name: (r) => r.name, price: (r) => r.price, stock: (r) => r.stock, createdAt: (r) => r.createdAt ?? "", category: (r) => r.category, added: (r) => (r.builtIn ? 1 : 0),
    });
    return paged(request, rows, { filtered: rows.length, all: products().length, added: products().filter((p) => !isBuiltIn(p.id)).length, lowThreshold: low });
  }),

  route("admin.products.save", async ({ request, params }) => {
    const staff = requireAdmin(request, "catalog");
    const input = await body<ProductInput>(request);
    const isNew = params.id === "new";
    const prev = isNew ? undefined : products().find((p) => p.id === params.id);
    if (!isNew && !prev) return notFound("Product", params.id);
    const id = isNew ? slugify(input.id || "") || slugify(input.name ?? "") : String(params.id);
    if (isNew && products().some((p) => p.id === id)) return conflict("ID_TAKEN", `A product with ID “${id}” already exists. Change the name or use Edit.`);
    const fields = validateProductInput({ ...input, weighed: !!input.weighed, variants: input.variants ?? [], images: input.images ?? [], optionGroups: input.optionGroups ?? [], tags: input.tags ?? [] }, { categories: categories(), requirePhoto: true });
    if (!id) fields.name ??= "Name is required (3+ characters).";
    if (Object.keys(fields).length) return invalid(fields);
    const rec = applyInput(id, input, prev);
    const wasOut = prev ? totalStock(prev) === 0 : false;
    if (prev) Object.keys(prev).forEach((k) => delete (prev as unknown as Record<string, unknown>)[k]);
    if (prev) Object.assign(prev, rec);
    else products().unshift(rec);
    if (wasOut && totalStock(rec) > 0) sendStockAlerts(id);
    if (rec.status !== "active") removeFromCarts(id);
    persist();
    audit(staff, isNew ? "Product created" : "Product updated", `${rec.name} (${id})`);
    return isNew ? created(toAdminProduct(rec), `/v1/admin/products/${id}`) : ok(toAdminProduct(rec));
  }),

  route("admin.products.delete", ({ request, params }) => {
    const staff = requireAdmin(request, "catalog");
    const i = products().findIndex((p) => p.id === params.id);
    if (i < 0) return notFound("Product", params.id);
    if (isBuiltIn(String(params.id))) return conflict("BUILT_IN", "Demo catalogue products can be edited but not deleted.");
    const [p] = products().splice(i, 1);
    removeFromCarts(p.id);
    persist();
    audit(staff, "Product deleted", `${p.name} (${p.id})`);
    return noContent();
  }),

  route("admin.products.bulk", async ({ request }) => {
    const staff = requireAdmin(request, "catalog");
    const b = await body<BulkAction>(request);
    if (!Array.isArray(b.ids) || !b.ids.length) return invalid({ ids: "Select at least one product." });
    const statuses: ProductStatus[] = ["active", "draft", "archived"];
    if (b.action === "status" && !statuses.includes(b.status)) return invalid({ status: "Unknown status." });
    const result: BulkResult = { ok: [], failed: [] };
    for (const id of b.ids) {
      const p = products().find((x) => x.id === id);
      if (!p) {
        result.failed.push({ id, reason: "NOT_FOUND", message: `${id} was not found.` });
        continue;
      }
      if (b.action === "delete") {
        if (isBuiltIn(id)) {
          result.failed.push({ id, reason: "BUILT_IN", message: `${p.name}: demo catalogue products can be edited but not deleted.` });
          continue;
        }
        products().splice(products().indexOf(p), 1);
        removeFromCarts(id);
      } else if (b.action === "status") {
        p.status = b.status;
        if (b.status !== "active") removeFromCarts(id);
      } else return invalid({ action: "Unknown bulk action." });
      result.ok.push(id);
    }
    persist();
    audit(staff, b.action === "delete" ? "Products deleted (bulk)" : `Products set to ${b.status} (bulk)`, result.ok.join(", "));
    return ok(result);
  }),

  route("admin.products.bulkImport", async ({ request }) => {
    const staff = requireAdmin(request, "catalog");
    const b = await body<ImportRequest>(request);
    if (!b.csv?.trim()) return invalid({ csv: "Choose a file or paste CSV text first." });
    const res = analyseCsv(b.csv, { categories: categories(), optionLibrary: optionLibrary(), exists: (id) => products().some((p) => p.id === id), updateExisting: !!b.updateExisting });
    if (res.fatal) return invalid({ csv: res.fatal });
    const out: ImportResult = { created: 0, updated: 0, failed: [] };
    for (const r of res.rows) {
      if (!r.product) {
        out.failed.push({ line: r.line, errors: r.errors });
        continue;
      }
      const prev = products().find((p) => p.id === r.id);
      // a CSV row has no photo: keep the existing photos and ratings when updating
      const input = prev && !r.product.images.length ? { ...r.product, images: prev.images ?? [] } : r.product;
      const rec = applyInput(r.id, input, prev);
      if (prev) Object.assign(prev, rec);
      else products().unshift(rec);
      if (prev) out.updated++;
      else out.created++;
    }
    persist();
    audit(staff, "Products imported (CSV)", `${out.created} new, ${out.updated} updated, ${out.failed.length} failed`);
    return ok(out);
  }),

  route("admin.media.upload", async ({ request }) => {
    requireAdmin(request);
    let file: File | null = null;
    try {
      const form = await request.formData();
      const f = form.get("file");
      file = f instanceof File ? f : null;
    } catch {
      /* not multipart */
    }
    if (!file) return invalid({ file: "Choose an image to upload." });
    if (!/^image\/(jpeg|png|webp)$/.test(file.type)) return invalid({ file: `${file.name} isn't a JPG, PNG or WebP image.` });
    if (file.size > 5 * 1024 * 1024) return problem(413, "PAYLOAD_TOO_LARGE", "FILE_TOO_LARGE", "Images can be up to 5 MB.");
    const data: MediaUpload = { id: `med_${nextId("media", 1000)}`, url: await toDataUrl(file), size: file.size };
    return created(data);
  }),

  // ---------------- categories
  route("admin.categories.save", async ({ request, params }) => {
    const staff = requireAdmin(request, "catalog");
    const b = await body<CategoryInput>(request);
    const label = (b.label ?? "").trim();
    const isNew = params.id === "new";
    const existing = isNew ? undefined : categories().find((c) => c.id === params.id);
    if (!isNew && !existing) return notFound("Category", params.id);
    if (!label) return invalid({ label: "Category name is required." });
    if (label.length > 40) return invalid({ label: "Category name must be 40 characters or fewer." });
    if (categories().some((c) => c !== existing && c.label.toLowerCase() === label.toLowerCase())) return conflict("NAME_TAKEN", `"${label}" already exists.`);
    const emoji = (b.emoji ?? "").trim() || "📦";
    if (existing) {
      Object.assign(existing, { label, emoji });
      persist();
      audit(staff, "Category updated", label);
      return ok(categoryWithCounts(existing));
    }
    const subs = [...new Set((b.subcategories ?? []).map((s) => s.trim()).filter(Boolean))];
    if (!subs.length) return invalid({ subcategories: "Add at least one subcategory. Products need one." });
    const id = uniqueId(label, (x) => categories().some((c) => c.id === x), "category");
    const cat: Category = { id, label, emoji, subcategories: [] };
    for (const s of subs) cat.subcategories.push({ id: uniqueId(s, (x) => cat.subcategories.some((y) => y.id === x), "sub"), label: s });
    categories().push(cat);
    persist();
    audit(staff, "Category created", label);
    return created(categoryWithCounts(cat));
  }),

  route("admin.categories.delete", ({ request, params }) => {
    const staff = requireAdmin(request, "catalog");
    const i = categories().findIndex((c) => c.id === params.id);
    if (i < 0) return notFound("Category", params.id);
    const c = categories()[i];
    const n = products().filter((p) => p.category === c.id).length;
    if (n) return conflict("NOT_EMPTY", `${c.label} still has ${n} product(s). Move or delete them first.`);
    if (categories().length <= 1) return rule("LAST_CATEGORY", "Keep at least one category.");
    categories().splice(i, 1);
    persist();
    audit(staff, "Category deleted", c.label);
    return noContent();
  }),

  route("admin.subcategories.save", async ({ request, params }) => {
    const staff = requireAdmin(request, "catalog");
    const c = categories().find((x) => x.id === params.id);
    if (!c) return notFound("Category", params.id);
    const label = String((await body<{ label?: string }>(request)).label ?? "").trim();
    if (!label) return invalid({ label: "Subcategory name is required." });
    if (label.length > 40) return invalid({ label: "Subcategory name must be 40 characters or fewer." });
    if (c.subcategories.some((s) => s.label.toLowerCase() === label.toLowerCase())) return conflict("NAME_TAKEN", `${label} already exists in ${c.label}.`);
    const sub = { id: uniqueId(label, (x) => c.subcategories.some((s) => s.id === x), "sub"), label, productCount: 0 };
    c.subcategories.push({ id: sub.id, label });
    persist();
    audit(staff, "Subcategory added", `${c.label} › ${label}`);
    return created(sub);
  }),

  route("admin.subcategories.delete", ({ request, params }) => {
    const staff = requireAdmin(request, "catalog");
    const c = categories().find((x) => x.id === params.id);
    const s = c?.subcategories.find((x) => x.id === params.subId);
    if (!c || !s) return notFound("Subcategory", params.subId);
    const n = products().filter((p) => p.category === c.id && p.subcategory === s.id).length;
    if (n) return conflict("NOT_EMPTY", `${s.label} still has ${n} product(s). Move them first.`);
    if (c.subcategories.length <= 1) return rule("LAST_SUBCATEGORY", `${c.label} needs at least one subcategory.`);
    c.subcategories = c.subcategories.filter((x) => x !== s);
    persist();
    audit(staff, "Subcategory removed", `${c.label} › ${s.label}`);
    return noContent();
  }),

  // ---------------- option library
  route("admin.options.get", ({ request }) => {
    requireAdmin(request, "catalog");
    return ok(optionLibrary().map((g) => ({ ...g, usage: optionUsage(g.id), choices: g.choices.map((c) => ({ ...c, usage: optionUsage(g.id, c.label) })) })));
  }),

  route("admin.options.save", async ({ request }) => {
    const staff = requireAdmin(request, "catalog");
    const groups = (await body<{ groups?: OptionGroup[] }>(request)).groups;
    if (!Array.isArray(groups)) return invalid({ groups: "Send the option groups." });
    // Same rules as the prototype store (addOptionChoice / setOptionChoicePrice / addOptionGroup / delete…).
    const fields: Record<string, string> = {};
    const ids = new Set<string>();
    const groupNames = new Set<string>();
    // Option labels identify options in carts and orders, so they must be unique across all groups.
    const owner = new Map<string, string>();
    groups.forEach((g, gi) => {
      const name = g.label?.trim() ?? "";
      if (!name) fields[`groups.${gi}.label`] = "Group name is required.";
      else if (name.length > 40) fields[`groups.${gi}.label`] = "Group name must be 40 characters or fewer.";
      else if (groupNames.has(name.toLowerCase()) || ids.has(g.id)) fields[`groups.${gi}.label`] = `“${name}” already exists.`;
      groupNames.add(name.toLowerCase());
      ids.add(g.id);
      if (g.type !== "single" && g.type !== "multi") fields[`groups.${gi}.type`] = "Choose how shoppers pick.";
      g.choices.forEach((c, ci) => {
        const label = c.label?.trim() ?? "";
        if (!label) fields[`groups.${gi}.choices.${ci}.label`] = "Option name is required.";
        else if (label.length > 40) fields[`groups.${gi}.choices.${ci}.label`] = "Option name must be 40 characters or fewer.";
        else if (owner.has(label.toLowerCase())) fields[`groups.${gi}.choices.${ci}.label`] = `“${label}” already exists in ${owner.get(label.toLowerCase())}.`;
        else owner.set(label.toLowerCase(), name);
        const pr = Number(c.price);
        if (!(pr >= 0 && pr <= 999)) fields[`groups.${gi}.choices.${ci}.price`] = "Price must be between RM0 and RM999.";
      });
    });
    if (Object.keys(fields).length) return invalid(fields);
    const before = optionLibrary();
    if (before.some((g) => g.id === "cutting") && !groups.some((g) => g.id === "cutting")) return conflict("IN_USE", "Cutting Type is used for cut selection and can't be deleted.");
    for (const g of before) {
      const next = groups.find((x) => x.id === g.id);
      if (!next) {
        const n = optionUsage(g.id);
        if (n) return conflict("IN_USE", `${g.label} is used on ${n} product(s). Untick its options on those products first.`);
        continue;
      }
      for (const c of g.choices) {
        if (next.choices.some((x) => x.label === c.label)) continue;
        const n = optionUsage(g.id, c.label);
        if (n) return conflict("IN_USE", `${c.label} is offered on ${n} product(s). Untick it on those products first.`);
      }
    }
    const saved: OptionGroup[] = groups.map((g) => ({
      id: g.id && g.id !== "new" ? g.id : uniqueId(g.label, (x) => groups.some((y) => y.id === x) || before.some((y) => y.id === x), "group"),
      label: g.label.trim(), type: g.type, choices: g.choices.map((c) => ({ label: c.label.trim(), price: Math.round(Number(c.price) * 100) / 100 })),
    }));
    // group renames and type changes follow through to the products that offer them (per-product prices stay)
    for (const p of products()) for (const pg of p.optionGroups ?? []) {
      const g = saved.find((x) => x.id === pg.id);
      if (g) Object.assign(pg, { label: g.label, type: g.type });
    }
    before.splice(0, before.length, ...saved);
    persist();
    audit(staff, "Option library saved", saved.map((g) => `${g.label} (${g.choices.length})`).join(", "));
    return ok(saved.map((g) => ({ ...g, usage: optionUsage(g.id), choices: g.choices.map((c) => ({ ...c, usage: optionUsage(g.id, c.label) })) })));
  }),

  // ---------------- inventory
  route("admin.inventory.list", ({ request }) => {
    requireAdmin(request, "catalog");
    const q = query(request);
    const low = lowThreshold(request);
    const l: Lang = "en";
    // Stock per product like the prototype's stockOf: weighed products share one stock for all sizes.
    const all = products().map((p): InventoryRow => {
      const stock = stockOf(p);
      return {
        productId: p.id, name: productName(p, l), image: p.images?.[0] ?? null, emoji: p.emoji, category: p.category,
        soldByWeight: isWeighed(p), stock, lowStock: stock > 0 && stock <= low, waiting: stockAlertSubscribers(p.id).length,
        variants: p.variants.map((v) => ({ id: v.id, label: v.label, stock: v.stock ?? 0, active: v.active !== false })),
      };
    });
    let list = all;
    const show = q.get("show");
    if (show === "low") list = list.filter((r) => r.lowStock);
    if (show === "out") list = list.filter((r) => r.stock === 0);
    if (show === "waiting") list = list.filter((r) => r.waiting > 0);
    const text = (q.get("q") ?? "").trim().toLowerCase();
    if (text) list = list.filter((r) => r.name.toLowerCase().includes(text));
    const cat = q.get("category");
    if (cat) list = list.filter((r) => r.category === cat);
    if (q.get("sort")) list = sortBy(list, q.get("sort"), { stock: (r) => r.stock, name: (r) => r.name, waiting: (r) => r.waiting });
    return paged(request, list, {
      lowThreshold: low,
      counts: { products: all.length, low: all.filter((r) => r.lowStock).length, out: all.filter((r) => r.stock === 0).length, waiting: all.filter((r) => r.waiting > 0).length },
    });
  }),

  // Prototype setStock: sets every size (or one size) to the number; going from 0 to more notifies "Notify me" shoppers.
  route("admin.inventory.update", async ({ request, params }) => {
    const staff = requireAdmin(request, "catalog");
    const p = products().find((x) => x.id === params.productId);
    if (!p) return notFound("Product", params.productId);
    const b = await body<InventoryUpdate>(request);
    if (b.stock == null || String(b.stock).trim() === "" || !Number.isFinite(Number(b.stock))) return invalid({ stock: "Enter a whole number." });
    const n = Math.max(0, Math.round(Number(b.stock)));
    const variantId = b.variantId && b.variantId !== "all" ? b.variantId : null;
    const targets = variantId ? p.variants.filter((v) => v.id === variantId) : p.variants;
    if (!targets.length) return notFound("Size", String(variantId));
    const wasOut = !p.variants.some((v) => (v.stock ?? 0) > 0);
    targets.forEach((v) => (v.stock = n));
    const r = asRecord(p);
    if (!variantId && r.weightPoints) r.weightPoints = r.weightPoints.map((pt) => ({ ...pt, stock: n }));
    const alertsSent = wasOut && n > 0 ? sendStockAlerts(p.id) : 0;
    persist();
    audit(staff, "Stock updated", `${p.name}${variantId ? ` (${variantId})` : ""} → ${n}${b.reason?.trim() ? `. ${b.reason.trim()}` : ""}`);
    const res: InventoryUpdateResult = { productId: p.id, stock: stockOf(p), alertsSent };
    return ok(res);
  }),
];
