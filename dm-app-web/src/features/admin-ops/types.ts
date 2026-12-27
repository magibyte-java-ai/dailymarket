/* Back-office request/response types (admin.* contracts; shared models live in api/types.ts). */
import type { Address, Adjustment, EInvoice, Lang, Order, OrderHistoryEntry, OrderItem, OrderPayment, OrderStatus, OrderSummary, RefundRecord, Tracking } from "@/api/types";
import type { NotificationType, Outcome, Settlement } from "./logic";

// ---- dashboard & reports ----
export interface StageCount {
  id: OrderStatus;
  count: number;
  lagging: number;
}

export interface Dashboard {
  ordersToday: number;
  revenueToday: number;
  revenue7d: number;
  orders7d: number;
  lowStock: number | null;
  openClaims: number | null;
  activeCoupons: number | null;
  stages: StageCount[];
}

export interface DayRow {
  date: string;
  revenue: number;
  orders: number;
}

export interface TopProduct {
  productId: string;
  name: string;
  qty: number;
  sales: number;
}

export interface SalesReport {
  days: number;
  revenue: number;
  orders: number;
  aov: number;
  refunds: number;
  sst: number;
  byDay: DayRow[];
  topProducts: TopProduct[];
  coupons: { code: string; uses: number }[];
}

export type ReportType = "orders" | "products";

export interface LowStockItem {
  productId: string;
  name: string;
  stock: number;
  lowStock?: boolean;
  waiting?: number;
}

// ---- orders ----
export interface AdminOrderRow {
  id: string;
  createdAt: string;
  status: OrderStatus;
  customerStatus?: string;
  payment: { status: OrderPayment["status"] };
  paymentMethod: string | null;
  itemCount: number;
  total: number;
  deliveredAt?: string | null;
  customer: string;
  phone?: string;
  email?: string;
  method: string;
  deliveryDate?: string | null;
  /** delivery zone and slot, shown under the customer name like the prototype */
  zoneId?: string | null;
  slot?: string | null;
  trackingNumber?: string | null;
  hoursInStage: number;
  lagging: boolean;
}

export type ShipmentStatus = "packed" | "out_for_delivery" | "ready_for_pickup" | "delivered" | "failed";

export interface ShipmentInfo {
  status: ShipmentStatus | null;
  events: { status: ShipmentStatus; at: string; note?: string | null }[];
}

export interface AdminOrder extends Order {
  customer?: { id: string; name: string; email: string; phone?: string; orders: number; blocked: boolean } | null;
  shipment?: ShipmentInfo | null;
  /** staff-only notes about this customer (shown on their orders, newest first) */
  customerNotes?: { text: string; by: string; at: string }[];
}

export interface StatusResponse {
  id: string;
  status: OrderStatus;
  statusLabel: string;
  tracking: Tracking | null;
  history: OrderHistoryEntry[];
}

export interface BulkResult {
  requested: number;
  succeeded: number;
  errors: { index: number; id: string; code: string; message: string }[];
}

export interface AdjustBody {
  items: { index: number; actualGrams?: number | null; outcome: Outcome; substituteName?: string | null }[];
  note?: string;
}

export interface AdjustResponse {
  id: string;
  difference: number;
  final: number;
  settlement: Settlement;
  refund: RefundRecord | null;
  chargedFromHold: number;
  items: OrderItem[];
}

export interface RefundBody {
  amount: number;
  to: "original" | "wallet";
  reason: string;
}

export interface OrderNote {
  text: string;
  by: string;
  at: string;
}

export interface ShipmentResponse {
  id: string;
  status: ShipmentStatus | string;
  tracking: Tracking | null;
}

export type { Adjustment, EInvoice };

// ---- claims ----
export type ClaimStatus = "open" | "approved" | "rejected";

export interface AdminClaim {
  id: string;
  orderId: string;
  customer: string;
  customerId?: string | null;
  items: { index: number; qty: number; reason: string; name?: string; amount?: number }[];
  note?: string;
  photos: string[];
  resolution: "wallet" | "original" | "replace";
  amount: number;
  status: ClaimStatus;
  refundAmount?: number | null;
  refundTo?: "wallet" | "original" | null;
  reply?: string | null;
  resolvedAt?: string | null;
  createdAt: string;
}

export interface ResolveClaimBody {
  decision: "approved" | "rejected";
  amount?: number;
  to?: "wallet" | "original";
  note?: string;
}

export interface ResolveClaimResult {
  id: string;
  status: ClaimStatus;
  refundAmount: number;
  refund: { amount: number; to: string; status: string } | null;
}

// ---- customers ----
export interface CustomerRow {
  id: string;
  name: string;
  email: string;
  phone: string;
  orders: number;
  spent: number;
  last: string | null;
  blocked: boolean;
  status: string;
  lang: Lang;
  createdAt?: string;
}

export interface CustomerNote {
  index: number;
  text: string;
  by: string;
  at: string;
  visibleTo?: string;
}

export interface WalletTxn {
  id: string;
  type: "refund" | "referral" | "credit" | "debit" | "spend";
  amount: number;
  note: string;
  at: string;
}

export interface CustomerDetail extends Omit<CustomerRow, "orders"> {
  orders: OrderSummary[];
  orderCount: number;
  wallet: number;
  walletTxns: WalletTxn[];
  points: number;
  notes: CustomerNote[];
  addresses: Address[];
  blockedReason?: string | null;
}

export interface WalletAdjustResponse {
  balance: number;
  txn: WalletTxn;
  notified: boolean;
}

// ---- audit, staff, roles ----
export interface AuditEntry {
  id: string;
  at: string;
  staff: string;
  staffId: string | null;
  action: string;
  actionCode: string;
  entityType: string;
  entityId: string;
  detail?: string | null;
}

export interface StaffMember {
  id: string;
  name: string;
  email: string;
  role: string;
  active: boolean;
  invited: boolean;
  invitedAt?: string | null;
  lastLoginAt?: string | null;
}

export interface StaffSaveBody {
  name: string;
  email: string;
  role: string;
  active?: boolean;
}

export interface Role {
  id: string;
  label: string;
  permissions: string[];
  locked: boolean;
  staffCount: number;
}

export interface RolesView {
  permissions: { id: string; label: string }[];
  roles: Role[];
}

export interface RoleSaveBody {
  label?: string;
  permissions?: string[];
  copyFrom?: string;
}

// ---- notifications ----
export type Channel = "push" | "email" | "sms" | "whatsapp";

export interface SendNotificationBody {
  userId: string;
  type: NotificationType;
  template: string;
  channels: Channel[];
  data: Record<string, string>;
}
