import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/api/client";
import { isPostcode } from "@/lib/format";
import { cartKeys } from "@/features/cart/api";
import { locationStore, useLocationState } from "./location-store";
import type { DeliveryCalendar, DeliveryQuote, LocationOption, PickupInfo, SetLocationResult, ShopperLocation, SlotOption } from "./types";

export const deliveryKeys = {
  all: ["delivery"] as const,
  locations: (q: string) => ["delivery", "locations", q] as const,
  quote: (postcode: string) => ["delivery", "quote", postcode] as const,
  calendar: (postcode: string, method: string, month: string) => ["delivery", "calendar", postcode, method, month] as const,
  slots: (postcode: string, method: string, date: string) => ["delivery", "slots", postcode, method, date] as const,
  pickup: () => ["delivery", "pickup"] as const,
};

/** Contract: the shopper's delivery area, or null when not set. */
export function useShopperLocation(): { postcode: string; name: string; area?: string; zone: ShopperLocation["zone"] } | null {
  const loc = useLocationState();
  return loc ? { postcode: loc.postcode, name: loc.name, area: loc.area, zone: loc.zone } : null;
}

export function useLocations(q: string) {
  const term = q.trim();
  return useQuery({
    queryKey: deliveryKeys.locations(term),
    queryFn: ({ signal }) => api<LocationOption[]>("delivery.locations", { query: { q: term || undefined }, signal }),
    placeholderData: keepPreviousData,
    staleTime: 5 * 60_000,
  });
}

export function useSetLocation() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (loc: { name: string; area?: string; postcode: string }) => api<SetLocationResult>("delivery.setLocation", { body: loc }),
    meta: { silent: true },
    onSuccess: (res) => {
      locationStore.set({ name: res.name, area: res.area, postcode: res.postcode, zone: res.zone });
      void qc.invalidateQueries({ queryKey: cartKeys.all });
      void qc.invalidateQueries({ queryKey: deliveryKeys.all });
    },
  });
}

export function useDeliveryQuote(postcode: string | null | undefined) {
  const pc = (postcode ?? "").trim();
  return useQuery({
    queryKey: deliveryKeys.quote(pc),
    queryFn: ({ signal }) => api<DeliveryQuote>("delivery.quote", { query: { postcode: pc || undefined }, signal }),
    // "" = no postcode yet: default fees only
    enabled: postcode != null && (pc === "" || isPostcode(pc)),
    staleTime: 30_000,
    meta: { silent: true },
  });
}

export function useDeliveryCalendar(postcode: string | null | undefined, method: string, month: string, enabled = true) {
  const pc = (postcode ?? "").trim();
  return useQuery({
    queryKey: deliveryKeys.calendar(pc, method, month),
    queryFn: ({ signal }) => api<DeliveryCalendar>("delivery.calendar", { query: { postcode: pc, method, month }, signal }),
    enabled: enabled && isPostcode(pc),
    placeholderData: keepPreviousData,
    staleTime: 30_000,
  });
}

export function useDeliverySlots(postcode: string | null | undefined, method: string, date: string | null | undefined) {
  const pc = (postcode ?? "").trim();
  return useQuery({
    queryKey: deliveryKeys.slots(pc, method, date ?? ""),
    queryFn: ({ signal }) => api<SlotOption[]>("delivery.slots", { query: { postcode: pc, method, date: date ?? "" }, signal }),
    enabled: isPostcode(pc) && !!date,
    staleTime: 15_000,
  });
}

export function usePickupStores(enabled = true) {
  return useQuery({
    queryKey: deliveryKeys.pickup(),
    queryFn: ({ signal }) => api<PickupInfo>("delivery.pickupStores", { signal }),
    enabled,
    staleTime: 5 * 60_000,
  });
}
