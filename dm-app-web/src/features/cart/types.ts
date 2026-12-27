import type { Cart, CartLine, Promo, Substitution } from "@/api/types";

export interface AddToCartInput {
  productId: string;
  variantId: string;
  qty: number;
  cut?: string | null;
  addons?: string[];
}

export interface CartLinePatch {
  key: string;
  qty?: number;
  variantId?: string;
  cut?: string | null;
  addons?: string[];
}

export interface ApplyPromoResult {
  cart: Cart;
  promo: Promo;
  message: string;
}

export const SUBSTITUTION_OPTIONS: { id: Substitution; label: string; short: string; text: string }[] = [
  { id: "similar", label: "Replace with a similar item", short: "Replace with similar", text: "We pick the closest match (same type, similar size). You never pay more." },
  { id: "call", label: "Call me first", short: "Call me first", text: "We'll call before replacing. No answer = refund." },
  { id: "refund", label: "Don't replace, refund me", short: "Refund if unavailable", text: "Refund to your original payment method." },
];

/** "Wild Grouper | Kerapu Liar" → "Wild Grouper" (the prototype's shortName). */
export const shortName = (name: string) => name.split("|")[0].trim();

/** Edit a line on the product page with its size, cut, add-ons and quantity filled in (prototype cartEditHref). */
export const editHref = (l: Pick<CartLine, "productId" | "key">, from: "cart" | "checkout" = "cart") =>
  `/product/${encodeURIComponent(l.productId)}?edit=${encodeURIComponent(l.key)}&from=${from}`;
