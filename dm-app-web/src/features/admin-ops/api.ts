/* TanStack Query hooks for the admin operations area (the only place in features/admin-ops that calls the API). */
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, apiBlob, apiPage, type Query } from "@/api/client";
import type { EInvoice, RefundRecord, Session } from "@/api/types";
import { isApiError } from "@/api/errors";
import type {
  AdjustBody, AdjustResponse, AdminClaim, AdminOrder, AdminOrderRow, AuditEntry, CustomerDetail, CustomerNote, CustomerRow, Dashboard,
  OrderNote, RefundBody, ReportType, ResolveClaimBody, ResolveClaimResult, RoleSaveBody, Role, RolesView, SalesReport,
  SendNotificationBody, ShipmentResponse, StaffMember, StaffSaveBody, StatusResponse, WalletAdjustResponse,
} from "./types";
import type { OrderStatus } from "@/api/types";

export const adminOpsKeys = {
  all: ["admin-ops"] as const,
  dashboard: () => [...adminOpsKeys.all, "dashboard"] as const,
  orders: () => [...adminOpsKeys.all, "orders"] as const,
  orderList: (q: Query) => [...adminOpsKeys.orders(), "list", q] as const,
  order: (id: string) => [...adminOpsKeys.orders(), "detail", id] as const,
  claims: (q: Query) => [...adminOpsKeys.all, "claims", q] as const,
  customers: () => [...adminOpsKeys.all, "customers"] as const,
  customerList: (q: Query) => [...adminOpsKeys.customers(), "list", q] as const,
  customer: (id: string) => [...adminOpsKeys.customers(), "detail", id] as const,
  sales: (days: number) => [...adminOpsKeys.all, "sales", days] as const,
  audit: (q: Query) => [...adminOpsKeys.all, "audit", q] as const,
  staff: () => [...adminOpsKeys.all, "staff"] as const,
  roles: () => [...adminOpsKeys.all, "roles"] as const,
};

// ------------------------------------------------------------------ auth

export function useAdminLogin() {
  return useMutation({
    mutationFn: (b: { email: string; password: string }) => api<Session>("auth.login", { body: { ...b, admin: true } }),
    meta: { silent: true },
  });
}

// ------------------------------------------------------------------ dashboard & reports

export function useDashboard() {
  return useQuery({ queryKey: adminOpsKeys.dashboard(), queryFn: () => api<Dashboard>("admin.dashboard"), staleTime: 30_000 });
}

export function useSalesReport(days: number, enabled = true) {
  return useQuery({ queryKey: adminOpsKeys.sales(days), queryFn: () => api<SalesReport>("admin.reports.sales", { query: { days } }), enabled, placeholderData: keepPreviousData });
}

/** Saves a Blob as a file (CSV exports). */
export function saveBlob(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function useExportReport() {
  return useMutation({
    mutationFn: async ({ type, days }: { type: ReportType; days: number }) => {
      const { blob, filename } = await apiBlob("admin.reports.export", { params: { type }, query: { days } });
      saveBlob(blob, filename === "download" ? `dailymarket-${type}-last-${days}-days.csv` : filename);
      return filename;
    },
  });
}

// ------------------------------------------------------------------ orders

export function useAdminOrders(q: Query, enabled = true) {
  return useQuery({ queryKey: adminOpsKeys.orderList(q), queryFn: () => apiPage<AdminOrderRow>("admin.orders.list", { query: q }), placeholderData: keepPreviousData, enabled });
}

export function useAdminOrder(id: string) {
  return useQuery({ queryKey: adminOpsKeys.order(id), queryFn: () => api<AdminOrder>("admin.orders.get", { params: { id } }) });
}

/**
 * "Find" in the admin bar: an exact order number (with or without "DM-" / "#") opens the order; anything else
 * searches the orders list. Resolves to the order id, or null when there is no such order.
 */
export function useFindOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async (text: string): Promise<string | null> => {
      const ref = text.trim().toUpperCase().replace(/^#/, "");
      for (const id of ref.startsWith("DM-") ? [ref] : [ref, `DM-${ref}`]) {
        try {
          const o = await qc.fetchQuery({ queryKey: adminOpsKeys.order(id), queryFn: () => api<AdminOrder>("admin.orders.get", { params: { id } }), retry: false });
          return o.id;
        } catch (e) {
          if (!isApiError(e) || e.status !== 404) throw e;
        }
      }
      return null;
    },
    meta: { silent: true },
  });
}

/** After any order write: refresh this order, the lists and the dashboard counters. */
function useOrderInvalidation(id?: string) {
  const qc = useQueryClient();
  return () => {
    if (id) void qc.invalidateQueries({ queryKey: adminOpsKeys.order(id) });
    void qc.invalidateQueries({ queryKey: [...adminOpsKeys.orders(), "list"] });
    void qc.invalidateQueries({ queryKey: adminOpsKeys.dashboard() });
  };
}

export function useUpdateOrderStatus(id: string) {
  const refresh = useOrderInvalidation(id);
  return useMutation({
    mutationFn: (b: { status: OrderStatus; note?: string; driverId?: string }) => api<StatusResponse>("admin.orders.updateStatus", { params: { id }, body: b }),
    onSuccess: refresh,
  });
}

/** Moves one order from a list row (no detail cache to update). */
export function useMoveOrder() {
  const refresh = useOrderInvalidation();
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, status, note }: { id: string; status: OrderStatus; note?: string }) => api<StatusResponse>("admin.orders.updateStatus", { params: { id }, body: { status, note } }),
    onSuccess: (r) => {
      refresh();
      void qc.invalidateQueries({ queryKey: adminOpsKeys.order(r.id) });
    },
  });
}

export function useAdjustOrder(id: string) {
  const refresh = useOrderInvalidation(id);
  return useMutation({
    mutationFn: (b: AdjustBody) => api<AdjustResponse>("admin.orders.adjust", { params: { id }, body: b }),
    onSuccess: refresh,
  });
}

export function useRefundOrder(id: string) {
  const refresh = useOrderInvalidation(id);
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ idempotencyKey, ...b }: RefundBody & { idempotencyKey: string }) => api<RefundRecord>("admin.orders.refund", { params: { id }, body: b, idempotencyKey }),
    onSuccess: () => {
      refresh();
      void qc.invalidateQueries({ queryKey: adminOpsKeys.customers() });
    },
    meta: { silent: true },
  });
}

export function useAddOrderNote(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (text: string) => api<OrderNote>("admin.orders.note", { params: { id }, body: { text } }),
    onSuccess: (note) => qc.setQueryData<AdminOrder>(adminOpsKeys.order(id), (o) => (o ? { ...o, notes: [...(o.notes ?? []), note] } : o)),
  });
}

export function useEinvoiceAction(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (b: { action: "issue" | "reject"; reason?: string }) => api<EInvoice>("admin.orders.einvoice", { params: { id }, body: b }),
    onSuccess: (einvoice) => qc.setQueryData<AdminOrder>(adminOpsKeys.order(id), (o) => (o ? { ...o, einvoice } : o)),
  });
}

export function useAssignDriver(id: string) {
  const refresh = useOrderInvalidation(id);
  return useMutation({
    mutationFn: (driverId: string) => api<ShipmentResponse>("admin.orders.assignDriver", { params: { id }, body: { driverId } }),
    onSuccess: refresh,
  });
}

// ------------------------------------------------------------------ claims

export function useClaims(q: Query) {
  return useQuery({ queryKey: adminOpsKeys.claims(q), queryFn: () => apiPage<AdminClaim>("admin.claims.list", { query: q }), placeholderData: keepPreviousData });
}

export function useResolveClaim() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, ...b }: ResolveClaimBody & { id: string }) => api<ResolveClaimResult>("admin.claims.resolve", { params: { id }, body: b }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: [...adminOpsKeys.all, "claims"] });
      void qc.invalidateQueries({ queryKey: adminOpsKeys.orders() });
      void qc.invalidateQueries({ queryKey: adminOpsKeys.customers() });
      void qc.invalidateQueries({ queryKey: adminOpsKeys.dashboard() });
    },
    meta: { silent: true },
  });
}

// ------------------------------------------------------------------ customers

export function useCustomers(q: Query, enabled = true) {
  return useQuery({ queryKey: adminOpsKeys.customerList(q), queryFn: () => apiPage<CustomerRow>("admin.customers.list", { query: q }), placeholderData: keepPreviousData, enabled });
}

export function useCustomer(id: string) {
  return useQuery({ queryKey: adminOpsKeys.customer(id), queryFn: () => api<CustomerDetail>("admin.customers.get", { params: { id } }) });
}

function useCustomerRefresh(id: string) {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: adminOpsKeys.customer(id) });
    void qc.invalidateQueries({ queryKey: [...adminOpsKeys.customers(), "list"] });
  };
}

export function useUpdateCustomer(id: string) {
  const refresh = useCustomerRefresh(id);
  return useMutation({
    mutationFn: (b: { blocked?: boolean; reason?: string; name?: string; lang?: string }) => api<{ id: string; blocked: boolean; status: string }>("admin.customers.update", { params: { id }, body: b }),
    onSuccess: refresh,
  });
}

export function useAddCustomerNote(id: string) {
  const refresh = useCustomerRefresh(id);
  return useMutation({ mutationFn: (text: string) => api<CustomerNote>("admin.customers.note", { params: { id }, body: { text } }), onSuccess: refresh });
}

export function useDeleteCustomerNote(id: string) {
  const refresh = useCustomerRefresh(id);
  return useMutation({ mutationFn: (index: number) => api<void>("admin.customers.deleteNote", { params: { id, index } }), onSuccess: refresh });
}

export function useWalletAdjust(id: string) {
  const refresh = useCustomerRefresh(id);
  return useMutation({
    mutationFn: ({ idempotencyKey, ...b }: { amount: number; note: string; idempotencyKey: string }) =>
      api<WalletAdjustResponse>("admin.customers.wallet", { params: { id }, body: b, idempotencyKey }),
    onSuccess: refresh,
    meta: { silent: true },
  });
}

// ------------------------------------------------------------------ audit, staff, roles

export function useAuditLog(q: Query) {
  return useQuery({ queryKey: adminOpsKeys.audit(q), queryFn: () => apiPage<AuditEntry>("admin.audit.list", { query: q }), placeholderData: keepPreviousData });
}

export function useStaff() {
  return useQuery({ queryKey: adminOpsKeys.staff(), queryFn: () => api<StaffMember[]>("admin.staff.list") });
}

function useStaffRefresh() {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: adminOpsKeys.staff() });
    void qc.invalidateQueries({ queryKey: adminOpsKeys.roles() });
  };
}

export function useSaveStaff() {
  const refresh = useStaffRefresh();
  return useMutation({
    mutationFn: ({ id, ...b }: StaffSaveBody & { id: string }) => api<StaffMember>("admin.staff.save", { params: { id }, body: b }),
    onSuccess: refresh,
    meta: { silent: true },
  });
}

export function useDeleteStaff() {
  const refresh = useStaffRefresh();
  return useMutation({ mutationFn: (id: string) => api<void>("admin.staff.delete", { params: { id } }), onSuccess: refresh });
}

export function useRoles() {
  return useQuery({ queryKey: adminOpsKeys.roles(), queryFn: () => api<RolesView>("admin.roles.list") });
}

export function useSaveRole() {
  const refresh = useStaffRefresh();
  return useMutation({
    mutationFn: ({ id, ...b }: RoleSaveBody & { id: string }) => api<Role>("admin.roles.save", { params: { id }, body: b }),
    onSuccess: refresh,
  });
}

export function useDeleteRole() {
  const refresh = useStaffRefresh();
  return useMutation({ mutationFn: (id: string) => api<void>("admin.roles.delete", { params: { id } }), onSuccess: refresh });
}

// ------------------------------------------------------------------ notifications

export function useSendNotification() {
  return useMutation({
    mutationFn: (b: SendNotificationBody) => api<{ queued: boolean; ids: string[] }>("notifications.send", { body: b }),
    meta: { silent: true },
  });
}
