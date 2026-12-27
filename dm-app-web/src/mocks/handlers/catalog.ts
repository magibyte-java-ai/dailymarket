/* Mock handlers: Storefront catalogue: catalog.categories/products/product/search/suggestions. */
import type { RequestHandler } from "msw";
import type { Category, Lang } from "@/api/types";
import { isSortId, matchesQuery, shortName, sortProducts } from "@/features/catalog/lib";
import type { ProductDetail, Suggestions } from "@/features/catalog/types";
import { summarizeReviews } from "@/features/reviews/lib";
import catalogSeed from "../seed/catalog.json";
import { currentUser, lang, notFound, ok, paged, query, route } from "../http";
import { categories, productName, products, reviews, term, toProduct, toSummary, type SeedProduct } from "../shared";
import { hasStockAlert } from "./stock";

const POPULAR = (catalogSeed as unknown as { popularSearches: string[] }).popularSearches;
const SEARCH_TERMS = (catalogSeed as unknown as { searchTerms: string[] }).searchTerms;

/** Products shoppers can see (admin drafts and archived items are hidden). */
export const visibleProducts = () => products().filter((p) => !p.status || p.status === "active");

export function categoryView(c: Category, l: Lang): Category {
  const live = visibleProducts();
  return {
    ...c,
    label: term(c.label, l),
    subcategories: c.subcategories.map((s) => ({ ...s, label: term(s.label, l), productCount: live.filter((p) => p.category === c.id && p.subcategory === s.id).length })),
  };
}

/** Text a search can match: names in every language (a shopper may type English, 中文 or BM), description, category, tags. */
function haystack(p: SeedProduct): string {
  const cat = categories().find((c) => c.id === p.category);
  const sub = cat?.subcategories.find((s) => s.id === p.subcategory);
  const langs: Lang[] = ["en", "zh", "ms"];
  const words = [
    ...langs.map((l) => productName(p, l)),
    p.description ?? "",
    ...(cat ? langs.map((l) => term(cat.label, l)) : []),
    ...(sub ? langs.map((l) => term(sub.label, l)) : []),
    ...(p.tags ?? []).flatMap((t) => langs.map((l) => term(t, l))),
  ];
  return words.join(" ");
}

export function searchProducts(q: string): SeedProduct[] {
  return visibleProducts().filter((p) => matchesQuery(haystack(p), q));
}

/** Product detail with the review summary computed from the reviews slice. */
export function productDetail(p: SeedProduct, request: Request): ProductDetail {
  const s = summarizeReviews(reviews().filter((r) => r.productId === p.id && (r.status ?? "published") === "published"));
  const user = currentUser(request);
  return {
    ...toProduct(p, lang(request)),
    rating: s.average,
    reviewCount: s.count,
    stockAlert: user?.kind === "customer" ? hasStockAlert(user.id, p.id) : false,
  };
}

const truthy = (v: string | null) => v === "true" || v === "1";

export const handlers: RequestHandler[] = [
  route("catalog.categories", ({ request }) => ok(categories().map((c) => categoryView(c, lang(request))))),

  route("catalog.products", ({ request }) => {
    const q = query(request);
    const l = lang(request);
    let list = visibleProducts();
    const category = q.get("category") ?? "";
    const ids = q.getAll("ids").flatMap((x) => x.split(",")).filter(Boolean);
    if (ids.length) list = ids.map((id) => list.find((p) => p.id === id)).filter((p): p is SeedProduct => !!p);
    if (category === "deals" || truthy(q.get("deals"))) list = list.filter((p) => !!p.compareAt);
    else if (category) list = list.filter((p) => p.category === category);
    const sub = q.get("subcategory");
    if (sub) list = list.filter((p) => p.subcategory === sub);
    const exclude = q.get("exclude");
    if (exclude) list = list.filter((p) => p.id !== exclude);
    let items = list.map((p) => toSummary(p, l));
    if (truthy(q.get("inStock"))) items = items.filter((p) => p.inStock);
    const sort = q.get("sort");
    if (!ids.length || sort) items = sortProducts(items, isSortId(sort) ? sort : "best");
    return paged(request, items);
  }),

  route("catalog.product", ({ request, params }) => {
    const p = visibleProducts().find((x) => x.id === String(params.id));
    if (!p) return notFound("Product", params.id);
    return ok(productDetail(p, request));
  }),

  route("catalog.search", ({ request }) => {
    const q = (query(request).get("q") ?? "").trim();
    const l = lang(request);
    const items = q ? searchProducts(q).map((p) => toSummary(p, l)) : [];
    const sort = query(request).get("sort");
    return paged(request, isSortId(sort) ? sortProducts(items, sort) : items);
  }),

  route("catalog.suggestions", ({ request }) => {
    const v = (query(request).get("q") ?? "").trim().toLowerCase();
    const l = lang(request);
    const pool = [...new Set([...SEARCH_TERMS, ...visibleProducts().map((p) => shortName(productName(p, l)))])];
    const terms = v ? pool.filter((x) => x.toLowerCase().includes(v)).slice(0, 8) : [];
    const data: Suggestions = { terms, recent: [], popular: POPULAR };
    return ok(data);
  }),
];
