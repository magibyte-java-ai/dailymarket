/* The low-stock alert level (prototype "Low-stock alert at", default 10). Kept in this browser and sent to the API
 * as ?lowThreshold= so Products and Inventory use the same number. */
import { useSyncExternalStore } from "react";
import { storage } from "@/lib/storage";

const KEY = "dm.admin.lowStock";
const listeners = new Set<() => void>();

export const getLowStock = (): number => {
  const n = storage.get<number>(KEY, 10);
  return Number.isInteger(n) && n >= 0 ? n : 10;
};

export function setLowStock(n: number) {
  storage.set(KEY, Math.max(0, Math.round(n) || 0));
  listeners.forEach((l) => l());
}

function subscribe(cb: () => void) {
  listeners.add(cb);
  return () => {
    listeners.delete(cb);
  };
}

export const useLowStockThreshold = () => useSyncExternalStore(subscribe, getLowStock, getLowStock);
