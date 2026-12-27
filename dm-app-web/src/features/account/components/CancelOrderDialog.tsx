import { useState } from "react";
import { toast } from "sonner";
import { errorMessage } from "@/api/errors";
import type { Order } from "@/api/types";
import { Spinner } from "@/components/common/states";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { useCancelOrder } from "../api";
import { CANCEL_REASONS } from "../status";

/** Cancel before packing, with a reason (prototype tracking.js confirmCancel → orders.cancel). */
export function CancelOrderDialog({ order, onClose }: { order: Order; onClose: () => void }) {
  const { t } = useI18n();
  const cancel = useCancelOrder(order.id);
  const [reason, setReason] = useState<string>(CANCEL_REASONS[0]);
  const paid = order.payment.status === "paid";

  const confirm = () =>
    cancel.mutate(
      { reason },
      {
        onSuccess: (r) => {
          toast.success(r.message);
          onClose();
        },
        onError: (err) => {
          toast.error(errorMessage(err));
          onClose();
        },
      },
    );

  return (
    <Dialog open onOpenChange={(o) => !o && !cancel.isPending && onClose()}>
      <DialogContent className="max-w-md">
        <DialogTitle>{t("Cancel order {id}?", { id: order.id })}</DialogTitle>
        <DialogDescription>
          {paid
            ? t("We'll refund {amount} to your original payment method within 3–7 working days.", { amount: formatRM(order.totals.total) })
            : t("Nothing has been charged for this order.")}
        </DialogDescription>
        <label className="field">
          <span className="field-label">{t("Reason")}</span>
          <select className="input" value={reason} onChange={(e) => setReason(e.target.value)}>
            {CANCEL_REASONS.map((r) => <option key={r} value={r}>{t(r)}</option>)}
          </select>
        </label>
        <div className="flex justify-end gap-2">
          <button type="button" className="btn btn-outline" onClick={onClose} disabled={cancel.isPending}>{t("Keep order")}</button>
          <button type="button" className="btn btn-danger" onClick={confirm} disabled={cancel.isPending}>
            {cancel.isPending && <Spinner className="text-white" />} {t("Cancel order")}
          </button>
        </div>
      </DialogContent>
    </Dialog>
  );
}
