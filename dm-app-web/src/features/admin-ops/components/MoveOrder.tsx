import { useState } from "react";
import { toast } from "sonner";
import type { OrderStatus } from "@/api/types";
import {
  AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription, AlertDialogFooter, AlertDialogHeader, AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { useI18n } from "@/i18n";
import { useMoveOrder } from "../api";
import { ORDER_STATUS_LABEL } from "../logic";

/**
 * "Move to…": moves an order to the chosen stage straight away (prototype events.js data-order-status), toasting
 * "DM-1 moved to Packed.". Canceling asks first because it can't be undone.
 */
export function useMoveOrderAction() {
  const { t } = useI18n();
  const move = useMoveOrder();
  const [cancelId, setCancelId] = useState<string | null>(null);

  const run = (id: string, status: OrderStatus) =>
    move.mutate({ id, status }, { onSuccess: () => toast.success(t("{id} moved to {status}.", { id, status: t(ORDER_STATUS_LABEL[status]) })) });

  const onMove = (id: string, status: OrderStatus) => (status === "canceled" ? setCancelId(id) : run(id, status));

  const dialog = (
    <AlertDialog open={!!cancelId} onOpenChange={(o) => !o && setCancelId(null)}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{t("Cancel {id}?", { id: cancelId ?? "" })}</AlertDialogTitle>
          <AlertDialogDescription>{t("Paid orders are refunded to the original payment method. The customer is notified.")}</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel>{t("Keep order")}</AlertDialogCancel>
          <AlertDialogAction className="bg-destructive text-white hover:bg-red-700" onClick={() => cancelId && run(cancelId, "canceled")}>{t("Cancel order")}</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );

  return { onMove, movingId: move.isPending ? (move.variables?.id ?? null) : null, dialog };
}
