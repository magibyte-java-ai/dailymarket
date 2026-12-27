import { useEffect, useMemo, useState } from "react";
import { useNavigate, useSearchParams } from "react-router";
import { Landmark, Lock, ShieldCheck } from "lucide-react";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { mockResponseSignature } from "../mock-signature";
import { WALLET_LABELS } from "../types";

/*
 * Mock iPay88 payment page (mock mode only, no store chrome). Stands in for the bank / card / e-wallet screens.
 * Approve, Decline or Cancel sends the shopper back to ResponseURL (/payment/return) with status, transId and a
 * mock signature, like iPay88's response POST.
 */
export default function MockGatewayPage() {
  const { t } = useI18n();
  const [q] = useSearchParams();
  const navigate = useNavigate();
  const refNo = q.get("RefNo") ?? "";
  const amount = q.get("Amount") ?? "0.00";
  const currency = q.get("Currency") ?? "MYR";
  const paymentId = q.get("PaymentId") ?? "";
  const method = q.get("xMethod") ?? "fpx";
  const [busy, setBusy] = useState<"approve" | "decline" | "cancel" | null>(null);
  useEffect(() => {
    document.title = "iPay88 · Secure payment";
  }, []);

  const finish = (result: "approve" | "decline" | "cancel") => {
    setBusy(result);
    const ok = result === "approve";
    const status = ok ? "1" : "0";
    const back = new URLSearchParams({
      orderId: refNo,
      status,
      transId: ok ? `T${Date.now().toString().slice(-9)}` : "",
      paymentId,
      amount,
      signature: mockResponseSignature(paymentId, refNo, amount, status, currency),
      ...(ok ? {} : { errDesc: result === "cancel" ? "Customer cancelled the payment." : method === "card" ? "Card declined by issuing bank." : "Transaction declined." }),
    });
    let path = "/payment/return";
    try {
      path = new URL(q.get("ResponseURL") ?? "", window.location.origin).pathname || path;
    } catch {
      /* default */
    }
    setTimeout(() => navigate(`${path}?${back.toString()}`, { replace: true }), 600);
  };

  if (!refNo)
    return (
      <div className="flex min-h-dvh items-center justify-center bg-stone-100 p-4 text-center text-sm">
        <p>{t("Invalid payment request (missing RefNo).")}</p>
      </div>
    );

  return (
    <div className="min-h-dvh bg-stone-100">
      <header className="bg-[#0b2a5b] px-4 py-3 text-white">
        <div className="mx-auto flex max-w-lg items-center justify-between">
          <span className="text-lg font-black tracking-tight">iPay<span className="text-[#f6a01a]">88</span></span>
          <span className="flex items-center gap-1 text-xs"><Lock className="size-3" /> {t("Secure payment")}</span>
        </div>
      </header>
      <main className="mx-auto max-w-lg space-y-4 p-4">
        <p className="rounded-lg bg-amber-100 px-3 py-2 text-center text-xs font-semibold text-amber-900">{t("MOCK GATEWAY: no real money moves. For testing only.")}</p>
        <section className="rounded-xl bg-white p-4 shadow-sm">
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
            <dt className="text-muted-foreground">{t("Merchant")}</dt><dd className="text-right font-semibold">DailyMarket Sdn Bhd</dd>
            <dt className="text-muted-foreground">{t("Reference")}</dt><dd className="text-right font-mono">{refNo}</dd>
            <dt className="text-muted-foreground">{t("Description")}</dt><dd className="text-right text-xs">{q.get("ProdDesc")}</dd>
            <dt className="text-muted-foreground">{t("Amount")}</dt><dd className="text-right text-xl font-bold">{currency} {formatRM(Number(amount)).replace("RM", "")}</dd>
          </dl>
        </section>

        <section className="rounded-xl bg-white p-4 shadow-sm">
          {method === "card" ? <CardScreen card={q.get("xCard")} /> : method === "ewallet" ? <WalletScreen wallet={q.get("xWallet") ?? "tng"} seed={refNo + amount} /> : <FpxScreen bank={q.get("xBank") ?? "Maybank2u"} />}
        </section>

        <div className="grid gap-2 sm:grid-cols-3">
          <button type="button" disabled={!!busy} onClick={() => finish("approve")} className="btn btn-primary btn-lg sm:col-span-3">{busy === "approve" ? t("Processing…") : t("Approve payment")}</button>
          <button type="button" disabled={!!busy} onClick={() => finish("decline")} className="btn btn-danger sm:col-span-2">{busy === "decline" ? t("Processing…") : t("Decline")}</button>
          <button type="button" disabled={!!busy} onClick={() => finish("cancel")} className="btn btn-outline">{t("Cancel")}</button>
        </div>
        <p className="flex items-center justify-center gap-1 text-[11px] text-muted-foreground"><ShieldCheck className="size-3" /> PCI DSS · 3-D Secure · FPX</p>
      </main>
    </div>
  );
}

function FpxScreen({ bank }: { bank: string }) {
  const { t } = useI18n();
  return (
    <div>
      <p className="flex items-center gap-2 text-sm font-bold"><Landmark className="size-4 text-[#0b2a5b]" /> FPX · {bank}</p>
      <p className="mt-1 text-xs text-muted-foreground">{t("You would now log in to {bank} and approve the payment.", { bank })}</p>
      <div className="mt-3 space-y-2 rounded-lg border border-dashed p-3 opacity-70" aria-hidden="true">
        <div className="h-9 rounded bg-stone-100 px-3 text-xs leading-9 text-stone-400">{t("Username")}</div>
        <div className="h-9 rounded bg-stone-100 px-3 text-xs leading-9 text-stone-400">••••••••</div>
      </div>
      <p className="mt-2 text-[11px] text-muted-foreground">{t("Mock: no login needed. Use the buttons below.")}</p>
    </div>
  );
}

function CardScreen({ card }: { card: string | null }) {
  const { t } = useI18n();
  const saved = card && card !== "new";
  return (
    <div>
      <p className="text-sm font-bold">{t("Credit / debit card")}</p>
      {saved ? (
        <p className="mt-1 text-sm">{card} <span className="text-xs text-muted-foreground">({t("saved card")})</span></p>
      ) : (
        <div className="mt-3 space-y-2 rounded-lg border border-dashed p-3 opacity-70" aria-hidden="true">
          <div className="h-9 rounded bg-stone-100 px-3 font-mono text-xs leading-9 text-stone-500">4111 1111 1111 1111</div>
          <div className="grid grid-cols-2 gap-2">
            <div className="h-9 rounded bg-stone-100 px-3 text-xs leading-9 text-stone-500">12 / 30</div>
            <div className="h-9 rounded bg-stone-100 px-3 text-xs leading-9 text-stone-500">CVV</div>
          </div>
        </div>
      )}
      <p className="mt-2 text-[11px] text-muted-foreground">{t("Mock: test card shown, nothing to type. 3-D Secure is skipped.")}</p>
    </div>
  );
}

function WalletScreen({ wallet, seed }: { wallet: string; seed: string }) {
  const { t } = useI18n();
  const cells = useMemo(() => {
    let h = 2166136261;
    return Array.from({ length: 21 * 21 }, (_, i) => {
      h = Math.imul(h ^ (seed.charCodeAt(i % seed.length) + i), 16777619) >>> 0;
      const x = i % 21;
      const y = Math.floor(i / 21);
      const finder = (x < 7 && y < 7) || (x > 13 && y < 7) || (x < 7 && y > 13);
      if (finder) {
        const fx = x > 13 ? x - 14 : x;
        const fy = y > 13 ? y - 14 : y;
        return fx === 0 || fx === 6 || fy === 0 || fy === 6 || (fx >= 2 && fx <= 4 && fy >= 2 && fy <= 4);
      }
      return (h & 3) === 0;
    });
  }, [seed]);
  return (
    <div className="text-center">
      <p className="text-sm font-bold">{WALLET_LABELS[wallet] ?? wallet}</p>
      <p className="mt-1 text-xs text-muted-foreground">{t("Scan with your {w} app to pay", { w: WALLET_LABELS[wallet] ?? "e-wallet" })}</p>
      <svg viewBox="0 0 21 21" className="mx-auto mt-3 size-44 rounded bg-white p-1 ring-1 ring-stone-200" role="img" aria-label={t("Payment QR code (mock)")} shapeRendering="crispEdges">
        {cells.map((on, i) => (on ? <rect key={i} x={i % 21} y={Math.floor(i / 21)} width="1" height="1" fill="#111" /> : null))}
      </svg>
      <p className="mt-2 text-[11px] text-muted-foreground">{t("Mock: tap Approve instead of scanning.")}</p>
    </div>
  );
}
