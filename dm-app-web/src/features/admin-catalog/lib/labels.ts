import type { Tone } from "@/components/admin/parts";
import type { ProductStatus } from "../types";

export const STATUS_TONE: Record<ProductStatus, Tone> = { active: "green", draft: "amber", archived: "gray" };
export const STATUS_LABEL: Record<ProductStatus, string> = { active: "Live", draft: "Draft", archived: "Archived" };

export const stockTone = (n: number, low = 10): Tone => (n === 0 ? "red" : n <= low ? "amber" : "green");

/** "09:30" → "9:30 am" (delivery slot builder). */
export function fmtTime(hhmm: string): string {
  const [h, m] = hhmm.split(":").map(Number);
  return `${h % 12 || 12}${m ? `:${String(m).padStart(2, "0")}` : ""} ${h < 12 ? "am" : "pm"}`;
}

export const DAYS = ["Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"];
