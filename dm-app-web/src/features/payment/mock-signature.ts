/*
 * Mock iPay88 signatures (mock mode only). The real gateway signs with SHA-256 over
 * MerchantKey + MerchantCode + RefNo + Amount(digits only) + Currency (request) and
 * MerchantKey + MerchantCode + PaymentId + RefNo + Amount + Currency + Status (response); the backend checks it.
 * Here a small synchronous FNV-1a hash stands in, shared by the mock gateway page and the mock handler.
 */
export const MOCK_MERCHANT_CODE = "M0DAILY";
const MOCK_MERCHANT_KEY = "mock-merchant-key";

function fnv1a(s: string): string {
  let h = 0x811c9dc5;
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 0x01000193) >>> 0;
  }
  // two rounds for a longer, signature-looking string
  let h2 = h ^ 0x5bd1e995;
  for (let i = s.length - 1; i >= 0; i--) {
    h2 ^= s.charCodeAt(i);
    h2 = Math.imul(h2, 0x01000193) >>> 0;
  }
  return h.toString(16).padStart(8, "0") + h2.toString(16).padStart(8, "0");
}

const digits = (amount: string) => amount.replace(/[.,]/g, "");

export function mockRequestSignature(refNo: string, amount: string, currency = "MYR"): string {
  return `mock${fnv1a(MOCK_MERCHANT_KEY + MOCK_MERCHANT_CODE + refNo + digits(amount) + currency)}`;
}

export function mockResponseSignature(paymentId: string, refNo: string, amount: string, status: "1" | "0", currency = "MYR"): string {
  return `mock${fnv1a(MOCK_MERCHANT_KEY + MOCK_MERCHANT_CODE + paymentId + refNo + digits(amount) + currency + status)}`;
}
