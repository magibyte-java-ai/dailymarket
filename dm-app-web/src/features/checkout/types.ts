import type { Cart, Order, PaymentType, Totals } from "@/api/types";

export interface PlaceOrderBody {
  fulfilment: Record<string, unknown>;
  contact: { fullName: string; email: string; phone: string };
  note: string;
  lineKeys?: string[];
  substitutionDefault?: string;
  payment: { type: PaymentType; bank?: string; wallet?: string; cardId?: string };
  usePoints?: boolean;
  useWallet?: boolean;
  einvoice?: { name: string; tin: string; idNo?: string; email: string; address?: string; saveProfile?: boolean } | null;
  consent: { pdpa: boolean; marketing: boolean };
  expectedTotal?: number;
}

export interface PlaceOrderResult {
  order: Order;
  next: "pay" | "done";
  payment?: { next: "redirect" | "none" };
}

export interface RewardsResult {
  totals: Totals | null;
  points: { balance: number; usable: number; value?: number; min?: number };
  wallet: { balance: number };
  cart?: Cart;
}
