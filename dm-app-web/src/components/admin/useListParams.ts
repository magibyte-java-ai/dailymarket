import { useCallback, useMemo } from "react";
import { useSearchParams } from "react-router";

/**
 * Admin list state kept in the URL (shareable, survives reload, back button works):
 * page, pageSize, sort ("createdAt,desc") and any filters (q, status, from, to…).
 *
 *   const list = useListParams({ sort: "createdAt,desc" });
 *   useQuery({ queryKey: ["admin", "orders", list.query], queryFn: () => apiPage("admin.orders.list", { query: list.query }) });
 *   <DataTable sort={list.sort} onSortChange={list.setSort} page={list.page} onPageChange={list.setPage} … />
 */
export function useListParams(defaults: { sort?: string; pageSize?: number } = {}) {
  const [params, setParams] = useSearchParams();

  const page = Math.max(1, Number(params.get("page") ?? 1) || 1);
  const pageSize = Number(params.get("pageSize") ?? defaults.pageSize ?? 20) || 20;
  const sort = params.get("sort") ?? defaults.sort ?? "";

  const update = useCallback(
    (patch: Record<string, string | number | null | undefined>, resetPage = true) => {
      setParams(
        (prev) => {
          const next = new URLSearchParams(prev);
          for (const [k, v] of Object.entries(patch)) {
            if (v == null || v === "") next.delete(k);
            else next.set(k, String(v));
          }
          if (resetPage && !("page" in patch)) next.delete("page");
          return next;
        },
        { replace: true },
      );
    },
    [setParams],
  );

  const filters = useMemo(() => {
    const out: Record<string, string> = {};
    params.forEach((v, k) => {
      if (!["page", "pageSize", "sort"].includes(k)) out[k] = v;
    });
    return out;
  }, [params]);

  const query = useMemo(() => ({ ...filters, page, pageSize, sort: sort || undefined }), [filters, page, pageSize, sort]);

  return {
    page, pageSize, sort, filters, query,
    get: (k: string) => params.get(k) ?? "",
    setFilter: (k: string, v: string | null) => update({ [k]: v }),
    setPage: (p: number) => update({ page: p }, false),
    setPageSize: (n: number) => update({ pageSize: n }),
    setSort: (s: string) => update({ sort: s }),
    reset: () => setParams(new URLSearchParams(), { replace: true }),
  };
}
