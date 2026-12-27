import type { ReactNode } from "react";
import { ArrowDown, ArrowUp, ArrowUpDown, ChevronLeft, ChevronRight } from "lucide-react";
import { Checkbox } from "@/components/ui/checkbox";
import { EmptyState, ErrorState, Spinner } from "@/components/common/states";
import type { PageMeta } from "@/api/types";
import { cn } from "@/lib/utils";

export interface Column<T> {
  key: string;
  header: ReactNode;
  cell: (row: T) => ReactNode;
  /** API sort field; makes the header clickable */
  sortKey?: string;
  className?: string;
  align?: "left" | "right" | "center";
}

interface Props<T> {
  columns: Column<T>[];
  rows: T[] | undefined;
  rowKey: (row: T) => string;
  meta?: PageMeta;
  loading?: boolean;
  error?: unknown;
  onRetry?: () => void;
  sort?: string;
  onSortChange?: (sort: string) => void;
  onPageChange?: (page: number) => void;
  onRowClick?: (row: T) => void;
  /** bulk selection */
  selected?: string[];
  onSelectedChange?: (ids: string[]) => void;
  empty?: { title: string; text?: string };
  /** shown above the table when rows are selected */
  bulkActions?: ReactNode;
  /** extra classes per row (e.g. highlight lagging orders) */
  rowClassName?: (row: T) => string | false | undefined;
}

/**
 * The admin table (server-side paging and sorting, like an Ant Design table): click a sortable header to cycle
 * asc → desc → default; select rows for bulk actions; keyboard-accessible row links via onRowClick.
 */
export function DataTable<T>(p: Props<T>) {
  const [sortField, sortDir] = (p.sort ?? "").split(",");
  const allIds = (p.rows ?? []).map(p.rowKey);
  const selected = p.selected ?? [];
  const allChecked = allIds.length > 0 && allIds.every((id) => selected.includes(id));

  const toggleSort = (key: string) => {
    if (!p.onSortChange) return;
    if (sortField !== key) p.onSortChange(`${key},asc`);
    else if (sortDir === "asc") p.onSortChange(`${key},desc`);
    else p.onSortChange("");
  };

  return (
    <div className="overflow-hidden rounded-xl border bg-white">
      {p.onSelectedChange && selected.length > 0 && (
        <div className="flex flex-wrap items-center gap-2 border-b bg-brand-50 px-4 py-2 text-sm">
          <span className="font-medium">{selected.length} selected</span>
          {p.bulkActions}
          <button className="btn btn-link btn-sm ml-auto" onClick={() => p.onSelectedChange?.([])}>Clear</button>
        </div>
      )}
      <div className="overflow-x-auto">
        <table className="w-full text-sm">
          <thead className="bg-muted/60 text-left text-xs text-muted-foreground">
            <tr>
              {p.onSelectedChange && (
                <th className="w-10 px-3 py-2.5">
                  <Checkbox checked={allChecked} onCheckedChange={(v) => p.onSelectedChange?.(v ? Array.from(new Set([...selected, ...allIds])) : selected.filter((id) => !allIds.includes(id)))} aria-label="Select all" />
                </th>
              )}
              {p.columns.map((c) => (
                <th key={c.key} className={cn("px-3 py-2.5 font-medium whitespace-nowrap", c.align === "right" && "text-right", c.align === "center" && "text-center", c.className)}>
                  {c.sortKey && p.onSortChange ? (
                    <button className="inline-flex items-center gap-1 hover:text-foreground" onClick={() => toggleSort(c.sortKey!)}>
                      {c.header}
                      {sortField === c.sortKey ? (sortDir === "desc" ? <ArrowDown className="size-3" /> : <ArrowUp className="size-3" />) : <ArrowUpDown className="size-3 opacity-40" />}
                    </button>
                  ) : (
                    c.header
                  )}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {p.loading && !p.rows ? (
              <tr><td colSpan={99}><div className="flex justify-center py-12"><Spinner /></div></td></tr>
            ) : p.error && !p.rows ? (
              <tr><td colSpan={99}><ErrorState error={p.error} onRetry={p.onRetry} /></td></tr>
            ) : !p.rows?.length ? (
              <tr><td colSpan={99}><EmptyState icon="🗂️" title={p.empty?.title ?? "Nothing here yet"} text={p.empty?.text} /></td></tr>
            ) : (
              p.rows.map((row) => {
                const id = p.rowKey(row);
                return (
                  <tr
                    key={id}
                    className={cn("border-t", p.onRowClick && "cursor-pointer hover:bg-brand-50/50", p.rowClassName?.(row), selected.includes(id) && "bg-brand-50/70")}
                    onClick={p.onRowClick ? () => p.onRowClick!(row) : undefined}
                    onKeyDown={p.onRowClick ? (e) => e.key === "Enter" && p.onRowClick!(row) : undefined}
                    tabIndex={p.onRowClick ? 0 : undefined}
                  >
                    {p.onSelectedChange && (
                      <td className="px-3 py-2.5" onClick={(e) => e.stopPropagation()}>
                        <Checkbox checked={selected.includes(id)} onCheckedChange={(v) => p.onSelectedChange?.(v ? [...selected, id] : selected.filter((x) => x !== id))} aria-label="Select row" />
                      </td>
                    )}
                    {p.columns.map((c) => (
                      <td key={c.key} className={cn("px-3 py-2.5 align-middle", c.align === "right" && "text-right tabular-nums", c.align === "center" && "text-center", c.className)}>
                        {c.cell(row)}
                      </td>
                    ))}
                  </tr>
                );
              })
            )}
          </tbody>
        </table>
      </div>
      {p.meta && p.meta.total > 0 && (
        <div className="flex items-center justify-between gap-2 border-t px-4 py-2 text-xs text-muted-foreground">
          <span>
            {(p.meta.page - 1) * p.meta.pageSize + 1}–{Math.min(p.meta.page * p.meta.pageSize, p.meta.total)} of {p.meta.total}
            {p.loading && <Spinner className="ml-2 inline size-3" />}
          </span>
          <div className="flex items-center gap-1">
            <button className="btn btn-outline btn-sm px-2" disabled={p.meta.page <= 1} onClick={() => p.onPageChange?.(p.meta!.page - 1)} aria-label="Previous page">
              <ChevronLeft className="size-4" />
            </button>
            <span className="px-2">Page {p.meta.page} of {Math.max(1, Math.ceil(p.meta.total / p.meta.pageSize))}</span>
            <button className="btn btn-outline btn-sm px-2" disabled={p.meta.page * p.meta.pageSize >= p.meta.total} onClick={() => p.onPageChange?.(p.meta!.page + 1)} aria-label="Next page">
              <ChevronRight className="size-4" />
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
