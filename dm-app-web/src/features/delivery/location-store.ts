import { useSyncExternalStore } from "react";
import { KEYS, storage } from "@/lib/storage";
import type { ShopperLocation } from "./types";

/*
 * The shopper's delivery area, kept in the browser (guests) and mirrored to the account (delivery.setLocation).
 * Outside React so the cart hooks can send the postcode with every cart call.
 */
type Listener = () => void;
const RECENTS_KEY = "dm.locationRecents";
const listeners = new Set<Listener>();
let current: ShopperLocation | null = storage.get<ShopperLocation | null>(KEYS.location, null);
let recents: ShopperLocation[] = storage.get<ShopperLocation[]>(RECENTS_KEY, []);

const emit = () => listeners.forEach((l) => l());

export const locationStore = {
  get: () => current,
  recents: () => recents,
  set(loc: ShopperLocation | null) {
    current = loc;
    if (loc) {
      storage.set(KEYS.location, loc);
      recents = [loc, ...recents.filter((r) => !(r.name === loc.name && r.postcode === loc.postcode))].slice(0, 4);
      storage.set(RECENTS_KEY, recents);
    } else storage.remove(KEYS.location);
    emit();
  },
  subscribe(l: Listener) {
    listeners.add(l);
    return () => {
      listeners.delete(l);
    };
  },
};

export function useLocationState(): ShopperLocation | null {
  return useSyncExternalStore(locationStore.subscribe, locationStore.get, locationStore.get);
}

export function useLocationRecents(): ShopperLocation[] {
  return useSyncExternalStore(locationStore.subscribe, locationStore.recents, locationStore.recents);
}
