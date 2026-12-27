import type { OrderPayment, OrderStatus, PickupStore, Tracking } from "@/api/types";

export interface TrackingStep {
  id: OrderStatus;
  label: string;
  done: boolean;
  current: boolean;
  at: string | null;
}

export interface TrackingInfo {
  orderId: string;
  status: OrderStatus;
  statusLabel?: string;
  fulfilmentType: "delivery" | "pickup";
  estimate: { title: string; text: string; date?: string | null; window?: string | null };
  steps: TrackingStep[];
  tracking: Tracking | null;
  live: { progress: number; distanceKm: number; etaMinutes: number; updatedAt: string } | null;
  events: { status: string; title: string; text: string; at: string }[];
  canCancel: boolean;
  help: { whatsapp: string; phone: string };
  payment?: Pick<OrderPayment, "status" | "method">;
  total?: number;
  itemCount?: number;
  details?: {
    store?: PickupStore | null;
    name?: string;
    date?: string | null;
    slot?: string | null;
    address?: string | null;
    recipient?: string;
    method?: string;
    zone?: string | null;
  };
}
