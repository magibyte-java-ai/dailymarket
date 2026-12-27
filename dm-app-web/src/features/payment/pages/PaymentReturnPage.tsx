import { useEffect, useRef, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router";
import { CircleX } from "lucide-react";
import { errorMessage } from "@/api/errors";
import type { Order, PaymentType } from "@/api/types";
import { Spinner } from "@/components/common/states";
import { snapshotOf } from "@/features/checkout/api";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { usePaymentMethods, useUpdatePayment } from "../api";
import { methodText } from "../types";

/** iPay88 sends the shopper back here: /payment/return?orderId=…&status=1|0&transId=…&signature=… */
export default function PaymentReturnPage() {
  const { t } = useI18n();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const orderId = params.get("orderId") ?? params.get("RefNo") ?? "";
  const status = params.get("status") ?? params.get("Status") ?? "0";
  const signature = params.get("signature") ?? params.get("Signature") ?? "";
  const update = useUpdatePayment();
  const [failed, setFailed] = useState<{ message: string; order: Order | null } | null>(null);
  const once = useRef(false);

  useEffect(() => {
    document.title = `${t("Payment")} | DailyMarket`;
    if (once.current || !orderId) return;
    once.current = true;
    const errDesc = params.get("errDesc") ?? params.get("ErrDesc") ?? "";
    // no gateway response (e.g. "choose another method"): nothing to record
    if (!signature) {
      setFailed({ message: errDesc || t("Payment was not completed. Your order is saved as Unpaid."), order: snapshotOf(orderId) });
      return;
    }
    update.mutate(
      {
        orderId,
        status: status === "1" ? "paid" : "failed",
        transactionId: params.get("transId") ?? params.get("TransId") ?? undefined,
        signature,
        paymentId: params.get("paymentId") ?? params.get("PaymentId") ?? undefined,
        amount: params.get("amount") ?? params.get("Amount") ?? undefined,
        errDesc: errDesc || undefined,
      },
      {
        onSuccess: (res) => {
          if (res.payment.status === "paid") navigate(`/checkout/placed/${encodeURIComponent(orderId)}`, { replace: true });
          else setFailed({ message: errDesc || res.message || t("Payment was not completed. Your order is saved as Unpaid."), order: res.order ?? snapshotOf(orderId) });
        },
        onError: (e) => setFailed({ message: errorMessage(e), order: snapshotOf(orderId) }),
      },
    );
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  if (!orderId)
    return (
      <div className="mx-auto max-w-md px-4 py-16 text-center">
        <p className="font-semibold">{t("This payment link is incomplete.")}</p>
        <Link to="/" className="btn btn-primary mt-4">{t("Back to home")}</Link>
      </div>
    );

  if (!failed)
    return (
      <div className="flex flex-col items-center gap-3 px-4 py-20 text-center" role="status">
        <Spinner className="size-8" />
        <p className="font-semibold">{t("Confirming your payment…")}</p>
        <p className="text-sm text-muted-foreground">{t("Do not close this window.")}</p>
      </div>
    );

  return <PaymentFailed orderId={orderId} message={failed.message} order={failed.order} />;
}

function PaymentFailed({ orderId, message, order }: { orderId: string; message: string; order: Order | null }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const [choosing, setChoosing] = useState(false);
  const total = order?.totals.total;
  const fulfil = order?.fulfilment.type ?? "delivery";
  const methods = usePaymentMethods(total, fulfil);
  const [type, setType] = useState<PaymentType>(order?.paymentMethod?.type ?? "fpx");
  const [bank, setBank] = useState(order?.paymentMethod?.bank ?? "Maybank2u");
  const [wallet, setWallet] = useState(order?.paymentMethod?.wallet ?? "tng");
  const [cardId, setCardId] = useState("new");
  const m = methods.data;

  const retry = (method?: { method: PaymentType; bank?: string; wallet?: string; cardId?: string }) =>
    navigate(`/payment/${encodeURIComponent(orderId)}`, { state: method ? { method } : null });

  return (
    <div className="mx-auto max-w-md px-4 py-10">
      <div className="card text-center" role="alert">
        <CircleX className="mx-auto size-12 text-rose-500" />
        <h1 className="mt-2 text-xl font-bold">{t("Payment not completed")}</h1>
        <p className="mt-1 text-sm text-muted-foreground">{message}</p>
        <p className="mt-2 text-xs text-muted-foreground">
          {t("Order {id} is saved.", { id: orderId })} {total != null && t("Amount due: {x}", { x: formatRM(total) })}
          {order?.paymentMethod && <> · {methodText(order.paymentMethod)}</>}
        </p>
        <div className="mt-5 grid gap-2">
          <button type="button" className="btn btn-primary btn-block" onClick={() => retry()}>{t("Try again")}</button>
          <button type="button" className="btn btn-outline btn-block" onClick={() => setChoosing((c) => !c)} aria-expanded={choosing}>{t("Choose another method")}</button>
        </div>
      </div>

      {choosing && (
        <form
          className="card mt-4 space-y-2"
          onSubmit={(e) => {
            e.preventDefault();
            retry({ method: type, bank: type === "fpx" ? bank : undefined, wallet: type === "ewallet" ? wallet : undefined, cardId: type === "card" ? cardId : undefined });
          }}
        >
          {!m ? (
            <div className="flex justify-center py-4"><Spinner /></div>
          ) : (
            <fieldset className="space-y-2">
              <legend className="card-title">{t("Payment method")}</legend>
              {([
                ["fpx", t("Online banking (FPX)")],
                ["card", t("Credit / debit card")],
                ["ewallet", t("E-wallet")],
                ["cod", m.cod.available ? t("Cash / card on delivery") : `${t("Cash / card on delivery")} (${t(m.cod.reason ?? "Not available")})`],
              ] as [PaymentType, string][]).map(([id, label]) => (
                <label key={id} className={cn("flex items-center gap-3 rounded-xl border p-3 text-sm", type === id ? "border-brand-600 bg-brand-50/60" : "border-stone-200", id === "cod" && !m.cod.available && "opacity-50")}>
                  <input type="radio" name="retry-method" checked={type === id} disabled={id === "cod" && !m.cod.available} onChange={() => setType(id)} className="size-4 accent-brand-600" />
                  {label}
                </label>
              ))}
              {type === "fpx" && (
                <select aria-label={t("Bank")} className="input" value={bank} onChange={(e) => setBank(e.target.value)}>
                  {m.fpxBanks.map((b) => <option key={b}>{b}</option>)}
                </select>
              )}
              {type === "ewallet" && (
                <select aria-label={t("E-wallet")} className="input" value={wallet} onChange={(e) => setWallet(e.target.value)}>
                  {m.eWallets.map((w) => <option key={w.id} value={w.id}>{w.label}</option>)}
                </select>
              )}
              {type === "card" && (
                <select aria-label={t("Card")} className="input" value={cardId} onChange={(e) => setCardId(e.target.value)}>
                  {m.cards.map((c) => <option key={c.id} value={c.id}>{c.brand} •••• {c.last4}</option>)}
                  <option value="new">{t("New card")}</option>
                </select>
              )}
            </fieldset>
          )}
          <button className="btn btn-primary btn-block" disabled={!m}>{type === "cod" ? t("Pay on delivery") : t("Continue to payment")}</button>
        </form>
      )}
      <p className="mt-4 text-center text-xs text-muted-foreground">
        <Link to={`/track/${encodeURIComponent(orderId)}`} className="underline">{t("Track this order")}</Link>
      </p>
    </div>
  );
}
