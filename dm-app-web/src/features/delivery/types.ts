import type { DeliveryMethod, Location, PickupStore, Zone } from "@/api/types";

export interface LocationOption extends Location {
  zone: Zone | null;
  available: boolean;
}

/** The shopper's chosen area ("Deliver to …"), kept in the browser and on the account. */
export interface ShopperLocation {
  name: string;
  area?: string;
  postcode: string;
  zone: Zone | null;
}

export interface SetLocationResult {
  name: string;
  area?: string;
  postcode: string;
  zone: Zone;
  standardFee: number | null;
  freeOver?: number | null;
}

export interface DeliveryQuote {
  postcode: string;
  /** null when asked without a postcode (default fees only) */
  zone: Zone | null;
  areas?: string;
  days?: number[];
  leadDays?: number;
  freeOver?: number | null;
  orderCutoffHour?: number;
  nextAvailable?: string | null;
  methods: DeliveryMethod[];
}

export type DayState = "available" | "past" | "beyond" | "holiday" | "closed" | "full";

export interface CalendarDay {
  date: string;
  state: DayState;
  reason: string;
}

export interface DeliveryCalendar {
  month: string;
  zone: Zone;
  firstBookable: string | null;
  lastBookable: string;
  firstMonth: string;
  lastMonth: string;
  days: CalendarDay[];
  zoneDays: number[];
  leadDays: number;
  orderCutoffHour: number;
}

export interface SlotOption {
  slot: string;
  state: "available" | "full";
}

export interface PickupInfo {
  stores: PickupStore[];
  slots: string[];
  dates: string[];
}
