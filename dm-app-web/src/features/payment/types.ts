import type { Order, OrderPayment, OrderStatus } from "@/api/types";

export interface PaymentMethods {
  fpxBanks: string[];
  cards: { id: string; brand: string; last4: string; exp: string }[];
  cardBrands?: string[];
  eWallets: { id: string; label: string }[];
  cod: { available: boolean; max: number; reason?: string | null };
  gateway?: string;
}

export type StartPaymentResult =
  | { url: string; formFields: Record<string, string>; method?: "GET" | "POST"; status?: undefined }
  | { status: "cod_due"; orderId: string; order?: Order; url?: undefined };

export interface PaymentUpdateResult {
  orderId: string;
  payment: OrderPayment;
  status: OrderStatus;
  message?: string;
  order?: Order;
}

export const WALLET_LABELS: Record<string, string> = { tng: "Touch 'n Go eWallet", grabpay: "GrabPay", shopeepay: "ShopeePay", boost: "Boost" };

/** "FPX · Maybank2u", "Visa •••• 4242", "GrabPay"… */
export function methodText(pm: Order["paymentMethod"] | undefined): string {
  if (!pm) return "";
  if (pm.type === "fpx") return `FPX · ${pm.bank ?? "online banking"}`;
  if (pm.type === "card") return pm.card && pm.card !== "new" ? pm.card : "a new card";
  if (pm.type === "ewallet") return WALLET_LABELS[pm.wallet ?? ""] ?? "your e-wallet";
  return "cash on delivery";
}
