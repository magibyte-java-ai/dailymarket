/* Account-area request/response types that are not shared models (api/types.ts has User, Address, Order…). */
import type { Order, OrderSummary, User } from "@/api/types";

export type NotificationType = "order" | "promo" | "stock";
export type NotificationChannel = "email" | "sms" | "whatsapp" | "push";
export type NotificationPrefs = Record<NotificationType, Record<NotificationChannel, boolean>>;

export interface Consents {
  pdpa: boolean;
  marketing: boolean;
  at?: string;
}

export interface EInvoiceProfile {
  name: string;
  tin: string;
  idNo?: string;
  email: string;
  address?: string;
}

/** GET /me */
export interface Me extends User {
  preferredAddressId?: string | null;
  hasPassword?: boolean;
  consents?: Consents;
  einvoiceProfile?: EInvoiceProfile | null;
  notificationPrefs?: NotificationPrefs;
}

/** PATCH /me */
export interface MeUpdate {
  name?: string;
  email?: string;
  phone?: string;
  lang?: User["lang"];
  currentPassword?: string;
  password?: string;
}

export interface OrderListItem extends OrderSummary {
  deliveredAt?: string | null;
}

export interface CancelResult {
  order: Order;
  refund: { status: string; amount: number; method: string; requestedAt: string } | null;
  message: string;
}

export interface ReorderResult {
  added: number;
  skipped: { productId: string; name?: string; reason: string }[];
}

export interface FileLink {
  url: string | null;
  expiresAt: string | null;
}

export interface WalletTxn {
  id: string;
  type: "refund" | "referral" | "credit" | "debit" | "spend";
  amount: number;
  note: string;
  ref?: string | null;
  at: string;
}
export interface Wallet {
  balance: number;
  currency?: "MYR";
  frozen?: boolean;
  txns: WalletTxn[];
}

export interface PointsTxn {
  id: string;
  type: "earn" | "redeem" | "restore" | "pending";
  points: number;
  note: string;
  ref?: string | null;
  status?: "pending" | "available";
  at: string;
}
export interface Points {
  balance: number;
  pending?: number;
  valueRM: number;
  rules: { earnPerRM: number; redeemPointsPerRM: number; minRedeem: number; maxShareOfItems: number };
  txns: PointsTxn[];
}

export interface ReferralInvite {
  name: string;
  status: "invited" | "joined" | "completed";
  reward: number;
  at: string;
}
export interface Referral {
  code: string;
  reward: number;
  minOrder: number;
  shareUrl?: string;
  redeemed: { code: string; at: string } | null;
  invites: ReferralInvite[];
}

export interface AppNotification {
  id: string;
  type: NotificationType;
  title: string;
  body: string;
  link?: string | null;
  orderId?: string | null;
  at: string;
  read: boolean;
  channels?: NotificationChannel[];
}

export type ClaimResolution = "wallet" | "original" | "replace";
export interface ClaimItem {
  index: number;
  productId?: string;
  name?: string;
  variant?: string;
  qty: number;
  reason: string;
  amount?: number;
}
export interface Claim {
  id: string;
  orderId: string;
  status: "open" | "approved" | "rejected";
  items: ClaimItem[];
  note?: string;
  photos?: string[];
  resolution: ClaimResolution;
  amount: number;
  refundAmount?: number;
  reply?: string | null;
  createdAt: string;
  resolvedAt?: string | null;
}
export interface ClaimInput {
  items: { index: number; qty: number; reason: string }[];
  note?: string;
  photos?: string[];
  resolution: ClaimResolution;
}

export interface CookieChoice {
  essential: true;
  analytics: boolean;
  marketing: boolean;
  at?: string;
}

export interface SavedCard {
  id: string;
  brand: string;
  last4: string;
  exp: string;
  default?: boolean;
}

export interface DataExport {
  status: "processing" | "ready";
  requestedAt: string;
  url: string | null;
  expiresAt: string | null;
}
