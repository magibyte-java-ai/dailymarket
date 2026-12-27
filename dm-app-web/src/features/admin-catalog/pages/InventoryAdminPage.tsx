import { useState } from "react";
import { toast } from "sonner";
import { DataTable, type Column } from "@/components/admin/DataTable";
import { useListParams } from "@/components/admin/useListParams";
import { PageHeader, StatCard } from "@/components/admin/parts";
import { ProductImage } from "@/components/common/states";
import { errorMessage } from "@/api/errors";
import { useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useInventory, useUpdateStock } from "../api";
import { RequirePerm, usePageTitle } from "../components/common";
import { setLowStock, useLowStockThreshold } from "../lib/lowStock";
import type { InventoryRow } from "../types";

export default function InventoryAdminPage() {
  return (
    <RequirePerm perm="catalog">
      <Inventory />
    </RequirePerm>
  );
}

const shortName = (name: string) => name.split("|")[0].trim();

function Inventory() {
  const { t } = useI18n();
  usePageTitle(t("Inventory"));
  const low = useLowStockThreshold();
  const list = useListParams({ pageSize: 50 });
  const inv = useInventory({ ...list.query, lowThreshold: low });
  const [threshold, setThreshold] = useState(String(low));
  const meta = inv.data?.meta;
  const show = list.get("show");

  const columns: Column<InventoryRow>[] = [
    {
      key: "name", header: t("Product"),
      cell: (r) => (
        <div className="flex min-w-52 items-center gap-2">
          <ProductImage src={r.image} emoji={r.emoji} alt="" className="size-9 shrink-0 rounded-lg border bg-white text-xl" />
          <span className="text-sm font-semibold">{shortName(r.name)}</span>
        </div>
      ),
    },
    { key: "sizes", header: t("Sizes"), cell: (r) => <span className="text-xs">{r.soldByWeight ? t("By weight (one stock for all sizes)") : r.variants.map((v) => v.label).join(", ")}</span> },
    {
      key: "stock", header: t("Stock"),
      cell: (r) => (
        <span className={cn("text-sm font-semibold", r.stock === 0 ? "text-destructive" : r.stock <= low && "text-amber-700")}>
          {r.stock}
          {r.waiting > 0 && <span className="ml-1 text-[10px] font-normal text-sky-700">🔔 {t("waiting")}</span>}
        </span>
      ),
    },
    { key: "update", header: t("Update"), cell: (r) => <StockForm row={r} /> },
  ];

  return (
    <div className="space-y-4">
      <PageHeader title={t("Inventory")} />
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatCard label={t("Products")} value={meta?.counts.products ?? "–"} />
        <StatCard label={t("Low stock (≤ {n})", { n: low })} value={meta?.counts.low ?? "–"} />
        <StatCard label={t("Out of stock")} value={meta?.counts.out ?? "–"} />
        <StatCard label={t("Back-in-stock requests")} value={meta?.counts.waiting ?? "–"} />
      </div>
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-2" role="group" aria-label={t("Show")}>
          {([["", t("All")], ["low", t("Low stock")], ["out", t("Out of stock")]] as const).map(([k, l]) => (
            <button
              key={k || "all"}
              type="button"
              aria-pressed={show === k}
              onClick={() => list.setFilter("show", k || null)}
              className={cn("rounded-full border px-3 py-1 text-xs font-semibold", show === k ? "border-brand-600 bg-brand-50 text-brand-700" : "border-input")}
            >
              {l}
            </button>
          ))}
        </div>
        <form
          className="flex items-center gap-2 text-xs"
          onSubmit={(e) => {
            e.preventDefault();
            setLowStock(Number(threshold));
            setThreshold(String(Math.max(0, Math.round(Number(threshold)) || 0)));
            toast.success(t("Low-stock level saved."));
          }}
        >
          <label htmlFor="low-n">{t("Low-stock alert at")}</label>
          <input id="low-n" name="n" type="number" min="0" className="input h-8 w-16" value={threshold} onChange={(e) => setThreshold(e.target.value)} />
          <button className="btn btn-outline btn-sm">{t("Save")}</button>
        </form>
      </div>
      <DataTable
        columns={columns}
        rows={inv.data?.items}
        rowKey={(r) => r.productId}
        meta={meta}
        loading={inv.isFetching}
        error={inv.error}
        onRetry={() => void inv.refetch()}
        onPageChange={list.setPage}
        empty={{ title: t("Nothing here"), text: t("No products match this filter.") }}
      />
      <p className="text-xs text-muted-foreground">{t("Stock goes down when orders are placed. Shoppers who tapped “Notify me” get a message when stock goes from 0 to more.")}</p>
    </div>
  );
}

/** "Set" saves the typed number for every size; "+10" adds 10 to the current stock (prototype setStock). */
function StockForm({ row }: { row: InventoryRow }) {
  const { t } = useI18n();
  const update = useUpdateStock();
  const [value, setValue] = useState(String(row.stock));
  const save = (n: number) =>
    update.mutate(
      { productId: row.productId, update: { variantId: "all", stock: n } },
      {
        onSuccess: (r) => {
          setValue(String(r.stock));
          toast.success(t("{name}: stock {n}.", { name: shortName(row.name), n: r.stock }));
        },
        onError: (e) => toast.error(errorMessage(e)),
      },
    );
  return (
    <form
      className="flex gap-1"
      onSubmit={(e) => {
        e.preventDefault();
        const add = (e.nativeEvent as SubmitEvent).submitter?.getAttribute("name") === "add";
        save(add ? row.stock + 10 : Math.max(0, Math.round(Number(value) || 0)));
      }}
    >
      <input name="stock" type="number" min="0" value={value} onChange={(e) => setValue(e.target.value)} className="input h-8 w-20" aria-label={t("Stock for {name}", { name: row.name })} />
      <button className="btn btn-outline btn-sm" disabled={update.isPending}>{t("Set")}</button>
      <button name="add" value="10" className="btn btn-ghost btn-sm" disabled={update.isPending}>+10</button>
    </form>
  );
}
