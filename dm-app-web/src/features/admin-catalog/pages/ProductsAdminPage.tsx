import { useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";
import { toast } from "sonner";
import { DataTable, type Column } from "@/components/admin/DataTable";
import { useListParams } from "@/components/admin/useListParams";
import { ConfirmButton, PageHeader, StatusBadge, type Tone } from "@/components/admin/parts";
import { ProductImage } from "@/components/common/states";
import { useAuth } from "@/auth/AuthProvider";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { useAdminCategories, useAdminProducts, useBulkProducts, useDeleteProduct } from "../api";
import { RequirePerm, usePageTitle } from "../components/common";
import { useLowStockThreshold } from "../lib/lowStock";
import type { AdminProductRow, BulkResult, ProductSource } from "../types";

/** Prototype "Sort by" options → API sort. */
const SORTS: [string, string, string][] = [
  ["name", "Name A–Z", "name,asc"],
  ["price-asc", "Price low → high", "price,asc"],
  ["price-desc", "Price high → low", "price,desc"],
  ["stock-asc", "Stock low → high", "stock,asc"],
  ["newest", "Added by admin first", "added,asc"],
];
const SOURCE_LABEL: Record<ProductSource, string> = { demo: "Demo catalogue", edited: "Demo (edited)", added: "Added by admin" };
const stockTone = (n: number): Tone => (n === 0 ? "red" : n < 10 ? "amber" : "green");

export default function ProductsAdminPage() {
  return (
    <RequirePerm perm="catalog">
      <ProductsList />
    </RequirePerm>
  );
}

function ProductsList() {
  const { t } = useI18n();
  usePageTitle(t("Products"));
  const navigate = useNavigate();
  const { can } = useAuth();
  const low = useLowStockThreshold();
  const list = useListParams({ sort: "name,asc", pageSize: 20 });
  const products = useAdminProducts({ ...list.query, lowThreshold: low });
  const categories = useAdminCategories();
  const bulk = useBulkProducts();
  const remove = useDeleteProduct();
  const [selected, setSelected] = useState<string[]>([]);
  const [q, setQ] = useState(list.get("q"));
  const [, setParams] = useSearchParams();

  const cats = categories.data ?? [];
  const cat = cats.find((c) => c.id === list.get("category"));
  const catLabel = (id: string) => cats.find((c) => c.id === id)?.label ?? id;
  const subLabel = (c: string, s?: string) => cats.find((x) => x.id === c)?.subcategories.find((x) => x.id === s)?.label ?? "";
  const sortKey = SORTS.find((s) => s[2] === list.sort)?.[0] ?? "";

  const stockF = list.get("stock");
  const source = list.get("source") as ProductSource | "";
  const flag = list.get("flag");
  const active = [
    list.get("q") && `“${list.get("q")}”`,
    cat?.label,
    cat && subLabel(cat.id, list.get("subcategory")),
    stockF && t({ in: "In stock", low: "Low stock", out: "Out of stock" }[stockF] ?? stockF),
    source && t(SOURCE_LABEL[source] ?? source),
    flag && t({ deal: "Deals", new: "New", promo: "On promotion", nophoto: "No photo" }[flag] ?? flag),
  ].filter(Boolean) as string[];

  const reportBulk = (r: BulkResult) => {
    if (r.ok.length) toast.success(t("{n} product(s) deleted.", { n: r.ok.length }));
    for (const f of r.failed.slice(0, 3)) toast.error(f.message);
    if (r.failed.length > 3) toast.error(t("{n} more could not be deleted.", { n: r.failed.length - 3 }));
    setSelected(r.failed.map((f) => f.id));
  };

  const columns: Column<AdminProductRow>[] = [
    {
      key: "name", header: t("Product"), sortKey: "name",
      cell: (p) => (
        <div className="flex min-w-56 items-center gap-3">
          <ProductImage src={p.image} emoji={p.emoji} alt="" className="size-10 shrink-0 rounded-lg border bg-white text-2xl" />
          <span className="min-w-0">
            <span className="block truncate font-semibold">{p.name}</span>
            <span className="block text-xs text-muted-foreground">
              {p.id} · {p.source === "added" ? <span className="font-semibold text-brand-700">{t("Added by admin")}</span> : t(SOURCE_LABEL[p.source])}
            </span>
          </span>
        </div>
      ),
    },
    { key: "category", header: t("Category"), cell: (p) => <span className="text-xs">{catLabel(p.category)}<span className="block text-muted-foreground">{subLabel(p.category, p.subcategory)}</span></span> },
    {
      key: "price", header: t("Price"), sortKey: "price",
      cell: (p) => (
        <span className="text-xs whitespace-nowrap">
          {formatRM(p.price)}{p.priceMax > p.price && ` – ${formatRM(p.priceMax)}`}
          {p.compareAt ? <span className="block text-muted-foreground line-through">{formatRM(p.compareAt)}</span> : null}
        </span>
      ),
    },
    { key: "sizes", header: t("Sizes"), cell: (p) => <span className="text-xs">{p.variants}{p.soldByWeight ? " × 50 g" : ""}</span> },
    { key: "stock", header: t("Stock"), sortKey: "stock", cell: (p) => <StatusBadge tone={stockTone(p.stock)}>{p.stock === 0 ? t("Out of stock") : p.stock}</StatusBadge> },
    {
      key: "flags", header: t("Flags"),
      cell: (p) => (
        <div className="flex flex-wrap gap-1 text-xs">
          {p.compareAt ? <span className="rounded bg-deal-50 px-1.5 text-deal">{t("Deal")}</span> : null}
          {p.isNew && <span className="rounded bg-brand-50 px-1.5 text-brand-700">{t("New")}</span>}
        </div>
      ),
    },
    {
      key: "actions", header: <span className="sr-only">{t("Actions")}</span>, align: "right",
      cell: (p) => (
        <div className="flex items-center justify-end gap-3 text-xs whitespace-nowrap" onClick={(e) => e.stopPropagation()}>
          <Link to={`/admin/products/${encodeURIComponent(p.id)}`} className="font-semibold text-brand-700 hover:underline">{t("Edit")}</Link>
          <Link to={`/product/${encodeURIComponent(p.id)}`} className="text-muted-foreground hover:underline" aria-label={t("View {name} in the shop", { name: p.name })}>{t("View")}</Link>
          {!p.builtIn && (
            <ConfirmButton
              className="text-destructive hover:underline"
              title={t("Delete product?")}
              description={t("“{name}” will be removed from the storefront, carts and wishlists. Past orders keep their record.", { name: p.name })}
              confirmLabel={t("Delete")}
              onConfirm={() => remove.mutate(p.id, { onSuccess: () => toast.success(t("Product deleted.")) })}
            >
              {t("Delete")}
            </ConfirmButton>
          )}
        </div>
      ),
    },
  ];

  const meta = products.data?.meta as (NonNullable<typeof products.data>["meta"] & { added?: number }) | undefined;
  const select = (name: string, label: string, value: string, options: [string, string][], onChange: (v: string) => void) => (
    <label className="field">
      <span className="field-label">{label}</span>
      <select name={name} className="input" value={value} onChange={(e) => onChange(e.target.value)}>
        {options.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
      </select>
    </label>
  );

  return (
    <div className="space-y-4">
      <PageHeader
        title={t("Products")}
        actions={can("catalog") && (
          <>
            <Link to="/admin/products/import" className="btn btn-secondary">⬆ {t("Bulk upload")}</Link>
            <Link to="/admin/products/new" className="btn btn-primary">+ {t("Add product")}</Link>
          </>
        )}
      />
      {/* Filters apply as soon as a dropdown changes; search applies on Enter or Search. */}
      <form role="search" className="card space-y-3 p-4" onSubmit={(e) => { e.preventDefault(); list.setFilter("q", q.trim() || null); }}>
        <div className="grid gap-3 sm:grid-cols-[2fr_1fr_1fr]">
          <label className="field">
            <span className="field-label">{t("Search")}</span>
            <input name="q" className="input" value={q} onChange={(e) => setQ(e.target.value)} placeholder={t("Name (any language) or product ID")} />
          </label>
          {select("category", t("Category"), list.get("category"), [["", t("All categories")], ...cats.map((c): [string, string] => [c.id, c.label])], (v) =>
            // A subcategory only makes sense inside its category.
            setParams((prev) => {
              const next = new URLSearchParams(prev);
              if (v) next.set("category", v);
              else next.delete("category");
              next.delete("subcategory");
              next.delete("page");
              return next;
            }, { replace: true }),
          )}
          {select("subcategory", t("Subcategory"), list.get("subcategory"), [["", cat ? t("All {x}", { x: cat.label.toLowerCase() }) : t("Pick a category first")], ...(cat?.subcategories ?? []).map((s): [string, string] => [s.id, s.label])], (v) => list.setFilter("subcategory", v || null))}
        </div>
        <div className="grid gap-3 sm:grid-cols-4">
          {select("stock", t("Stock"), stockF, [["", t("Any stock")], ["in", t("In stock")], ["low", t("Low stock (≤ {n})", { n: low })], ["out", t("Out of stock")]], (v) => list.setFilter("stock", v || null))}
          {select("source", t("Source"), source, [["", t("All products")], ["demo", t("Demo catalogue")], ["edited", t("Demo (edited)")], ["added", t("Added by admin")]], (v) => list.setFilter("source", v || null))}
          {select("flag", t("Show"), flag, [["", t("Any")], ["deal", t("Deals (was-price)")], ["new", t("New arrivals")], ["promo", t("On a promotion")], ["nophoto", t("Missing photo")]], (v) => list.setFilter("flag", v || null))}
          {select("sort", t("Sort by"), sortKey, [...(sortKey ? [] : [["", "—"] as [string, string]]), ...SORTS.map(([k, l]): [string, string] => [k, t(l)])], (v) => list.setSort(SORTS.find((s) => s[0] === v)?.[2] ?? "name,asc"))}
        </div>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <p className="text-xs text-muted-foreground" aria-live="polite">
            {meta && (
              <>
                {t("Showing")} <strong className="text-foreground">{meta.filtered ?? meta.total}</strong> {t("of {n} products", { n: meta.all ?? meta.total })}
                {active.length > 0 && <> · {active.map((a) => <span key={a} className="mr-1 rounded-full bg-brand-50 px-2 py-0.5 font-semibold text-brand-700">{a}</span>)}</>}
                {" · "}{t("{n} added by admin", { n: meta.added ?? 0 })}
              </>
            )}
          </p>
          <div className="flex gap-2">
            {active.length > 0 && <button type="button" className="btn btn-ghost btn-sm" onClick={() => { setQ(""); list.reset(); }}>{t("Clear filters")}</button>}
            <button className="btn btn-primary btn-sm">{t("Search")}</button>
          </div>
        </div>
      </form>
      <DataTable
        columns={columns}
        rows={products.data?.items}
        rowKey={(p) => p.id}
        meta={meta}
        loading={products.isFetching}
        error={products.error}
        onRetry={() => void products.refetch()}
        sort={list.sort}
        onSortChange={(s) => list.setSort(s || "name,asc")}
        onPageChange={list.setPage}
        onRowClick={(p) => navigate(`/admin/products/${encodeURIComponent(p.id)}`)}
        selected={selected}
        onSelectedChange={setSelected}
        empty={{ title: t("No products match.") }}
        bulkActions={
          <ConfirmButton
            className="btn btn-outline btn-sm text-destructive"
            disabled={bulk.isPending}
            title={t("Delete {n} product(s)?", { n: selected.length })}
            description={t("Products added by admin are removed from the storefront, carts and wishlists. Demo catalogue products can be edited but not deleted.")}
            confirmLabel={t("Delete")}
            onConfirm={() => bulk.mutate({ action: "delete", ids: selected }, { onSuccess: reportBulk })}
          >
            {t("Delete")}
          </ConfirmButton>
        }
      />
    </div>
  );
}
