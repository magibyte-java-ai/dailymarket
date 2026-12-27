import { useEffect, useRef, useState } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router";
import { Lock } from "lucide-react";
import { errorMessage, isApiError } from "@/api/errors";
import { snapshotOf } from "@/features/checkout/api";
import { useI18n } from "@/i18n";
import { useStartPayment, type StartPaymentInput } from "../api";
import { methodText } from "../types";

/** Hands the shopper to iPay88: auto-submits a hidden form with the signed fields (GET for the in-app mock gateway). */
export function submitToGateway(url: string, fields: Record<string, string>, method: "GET" | "POST" = "POST") {
  const form = document.createElement("form");
  form.method = method;
  form.action = url;
  form.style.display = "none";
  for (const [name, value] of Object.entries(fields)) {
    const input = document.createElement("input");
    input.type = "hidden";
    input.name = name;
    input.value = value;
    form.appendChild(input);
  }
  document.body.appendChild(form);
  form.submit();
}

export default function PaymentRedirectPage() {
  const { t } = useI18n();
  const { orderId = "" } = useParams();
  const navigate = useNavigate();
  const location = useLocation();
  const choice = (location.state as { method?: Omit<StartPaymentInput, "orderId"> } | null)?.method;
  const start = useStartPayment();
  const [error, setError] = useState<unknown>(null);
  /** one Idempotency-Key per attempt (StrictMode's double effect and retries of the same attempt reuse it) */
  const attempt = useRef({ key: crypto.randomUUID(), started: false });
  const snap = snapshotOf(orderId);

  const run = () => {
    setError(null);
    attempt.current.started = true;
    start.mutate(
      { input: { orderId, ...choice }, idempotencyKey: attempt.current.key },
      {
        onSuccess: (res) => {
          if (res.status === "cod_due") return navigate(`/checkout/placed/${encodeURIComponent(orderId)}`, { replace: true });
          // the mock gateway is a route of this app: a client-side GET; the real iPay88 page gets a form POST
          if (res.url.startsWith("/")) return navigate(res.url, { replace: true });
          submitToGateway(res.url, res.formFields, res.method ?? "POST");
        },
        onError: (e) => {
          if (isApiError(e) && e.reason === "ALREADY_PAID") return navigate(`/checkout/placed/${encodeURIComponent(orderId)}`, { replace: true });
          attempt.current.key = crypto.randomUUID();
          setError(e);
        },
      },
    );
  };

  useEffect(() => {
    document.title = `${t("Redirecting to payment")} | DailyMarket`;
    if (!attempt.current.started) run();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const via = methodText(choice?.method ? { type: choice.method, bank: choice.bank, wallet: choice.wallet } : snap?.paymentMethod);

  if (error)
    return (
      <div className="mx-auto max-w-md px-4 py-16 text-center" role="alert">
        <p className="text-lg font-bold">{t("We couldn't start the payment")}</p>
        <p className="mt-1 text-sm text-muted-foreground">{errorMessage(error)}</p>
        <div className="mt-6 flex flex-wrap justify-center gap-3">
          <button type="button" className="btn btn-primary" onClick={run}>{t("Try again")}</button>
          <Link to={`/payment/return?orderId=${encodeURIComponent(orderId)}&status=0&errDesc=${encodeURIComponent(t("Choose another payment method"))}`} className="btn btn-outline">{t("Choose another method")}</Link>
        </div>
      </div>
    );

  return (
    <div className="mx-auto max-w-md px-4 py-20 text-center" role="status" aria-live="polite">
      <p className="font-semibold">{t("Do not close this window.")}</p>
      <p className="mt-1 text-sm text-muted-foreground">
        {t("You will be redirected to iPay88 to complete your payment securely")}{via ? ` ${t("with {m}", { m: via })}` : ""}.
      </p>
      <div className="mx-auto mt-8 size-16 animate-spin rounded-full border-4 border-stone-200 border-t-brand-600" aria-hidden="true" />
      <p className="mt-8 flex items-center justify-center gap-1 text-[11px] text-muted-foreground"><Lock className="size-3" /> {t("All transactions are secure and encrypted")}</p>
    </div>
  );
}
