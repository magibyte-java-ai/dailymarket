/* Recent searches: the last 5, kept on this device (prototype store.addRecentSearch). */
import { useSyncExternalStore } from "react";
import { KEYS, storage } from "@/lib/storage";

const MAX = 5;
const listeners = new Set<() => void>();
let cache: string[] = storage.get<string[]>(KEYS.recentSearches, []);

/** Newest first, case-insensitive de-duplication. */
export function withRecent(list: string[], q: string, max = MAX): string[] {
  const t = q.trim();
  if (!t) return list;
  return [t, ...list.filter((x) => x.toLowerCase() !== t.toLowerCase())].slice(0, max);
}

function set(next: string[]) {
  cache = next;
  storage.set(KEYS.recentSearches, next);
  listeners.forEach((l) => l());
}

export const recentSearches = {
  get: () => cache,
  add: (q: string) => set(withRecent(cache, q)),
  remove: (q: string) => set(cache.filter((x) => x !== q)),
  clear: () => set([]),
  subscribe(l: () => void) {
    listeners.add(l);
    return () => void listeners.delete(l);
  },
};

export function useRecentSearches(): string[] {
  return useSyncExternalStore(recentSearches.subscribe, recentSearches.get, recentSearches.get);
}
