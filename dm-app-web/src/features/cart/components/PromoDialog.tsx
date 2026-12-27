import { useState, type FormEvent } from "react";
import { toast } from "sonner";
import { Check, ChevronDown, Tag } from "lucide-react";
import { errorMessage } from "@/api/errors";
import type { Cart, Promo } from "@/api/types";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { Spinner } from "@/components/common/states";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useApplyPromo, usePromos, useRemovePromo } from "../api";

/**
 * Promo code button in the checkout summary (prototype summary(): "Select or enter a code", the applied code with a
 * tick, or "min. spend not met") and the promo codes dialog.
 */
export function PromoCodeField({ cart }: { cart: Cart }) {
  const { t } = useI18n();
  const [open, setOpen] = useState(false);
  const promos = usePromos(!!cart.coupon);
  const code = cart.coupon;
  const totals = cart.totals;
  const valid = !!code && !!totals && (totals.discount > 0 || (totals.shippingSaved ?? 0) > 0);
  const st = code ? promos.data?.find((p) => p.code === code) : undefined;
  return (
    <>
      <button
        type="button"
        onClick={() => setOpen(true)}
        className="flex w-full items-center justify-between rounded-lg bg-stone-50 px-3 py-2 text-left ring-1 ring-stone-200 hover:ring-brand-600"
      >
        <span>
          <span className="block text-[10px] text-stone-500">{t("Promo code")}</span>
          <span className="flex items-center gap-1 text-sm font-semibold">
            {code ? (
              <>
                {code}{" "}
                {valid ? (
                  <span className="text-brand-600"><Check className="size-4" aria-label={t("applied")} /></span>
                ) : (
                  <span className="text-[11px] font-normal text-amber-700">{t("min. spend not met")}</span>
                )}
              </>
            ) : (
              t("Select or enter a code")
            )}
          </span>
        </span>
        <ChevronDown className="size-4 text-stone-500" />
      </button>
      {st && valid && st.maxUses != null && (
        <p className="mt-1 text-[11px] text-stone-500">{st.title} · {t("use {a} of {b}", { a: (st.used ?? 0) + 1, b: st.maxUses })}</p>
      )}
      <PromoDialog open={open} onOpenChange={setOpen} cart={cart} />
    </>
  );
}

/** Promo codes (prototype promoHtml()): enter a code, or apply one from the list; remove the current one. */
export function PromoDialog({ open, onOpenChange, cart }: { open: boolean; onOpenChange: (o: boolean) => void; cart: Cart }) {
  const { t } = useI18n();
  const promos = usePromos(open);
  const apply = useApplyPromo();
  const remove = useRemovePromo();
  const [code, setCode] = useState("");
  const subtotal = cart.totals?.subtotal ?? 0;

  const submit = (value: string) => {
    if (!value.trim()) return toast.error(t("That promo code is not valid."));
    apply.mutate(value, {
      onSuccess: (res) => {
        toast.success(res.message);
        setCode("");
        onOpenChange(false);
      },
      onError: (e) => toast.error(errorMessage(e)),
    });
  };
  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    submit(code);
  };

  const list = [...(promos.data ?? [])].sort((a, b) => (a.state === "active" ? 0 : 1) - (b.state === "active" ? 0 : 1));

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90dvh] overflow-y-auto p-6 sm:max-w-lg">
        <DialogTitle className="text-lg font-bold">{t("Promo code")}</DialogTitle>
        <DialogDescription className="sr-only">{t("Enter promo code")}</DialogDescription>
        <form onSubmit={onSubmit} className="mt-3 flex gap-2" noValidate>
          <input
            value={code}
            onChange={(e) => setCode(e.target.value)}
            placeholder={t("Enter promo code")}
            aria-label={t("Promo code")}
            autoComplete="off"
            className="input uppercase"
          />
          <button className="btn btn-primary" disabled={apply.isPending}>{apply.isPending ? <Spinner className="size-4 text-white" /> : t("Apply")}</button>
        </form>
        {promos.isLoading ? (
          <div className="flex justify-center py-6"><Spinner /></div>
        ) : (
          <ul className="mt-4 space-y-2">
            {list.map((p) => <PromoRow key={p.code} promo={p} subtotal={subtotal} busy={apply.isPending} onApply={() => submit(p.code)} />)}
          </ul>
        )}
        {cart.coupon && (
          <button
            type="button"
            className="mt-4 w-full text-center text-xs font-semibold text-rose-600 hover:underline"
            disabled={remove.isPending}
            onClick={() => remove.mutate()}
          >
            {t("Remove {code}", { code: cart.coupon })}
          </button>
        )}
      </DialogContent>
    </Dialog>
  );
}

function PromoRow({ promo: p, subtotal, busy, onApply }: { promo: Promo; subtotal: number; busy: boolean; onApply: () => void }) {
  const { t } = useI18n();
  const active = p.state === "active";
  const short = active && subtotal < p.min;
  const expiresAt = p.expiresAt?.slice(0, 10);
  return (
    <li className={cn("flex items-center gap-3 rounded-xl bg-stone-50 p-3", !active && "opacity-60")}>
      <span className="flex size-8 shrink-0 items-center justify-center rounded-full bg-white text-brand-700 ring-1 ring-stone-200"><Tag className="size-4" /></span>
      <span className="flex-1 text-xs">
        <span className="block text-sm font-semibold">{p.title}</span>
        {t("Min. Spend {x}", { x: formatRM(p.min) })}
        {expiresAt && <> · {p.state === "expired" ? t("Expired {d}", { d: expiresAt }) : t("Use by {d}", { d: expiresAt })}</>}
        {p.maxUses != null && (
          <span className="block text-stone-500">
            {t("Used {a}/{b}", { a: p.used ?? 0, b: p.maxUses })}
            {p.state === "used" ? ` · ${t("fully used")}` : ""}
          </span>
        )}
      </span>
      {active ? (
        short ? (
          <span className="text-right text-[11px] text-stone-500">{t("Spend {x} more", { x: formatRM(p.min - subtotal) })}</span>
        ) : (
          <button type="button" className="text-sm font-semibold text-brand-700 hover:underline" onClick={onApply} disabled={busy}>{t("Apply")}</button>
        )
      ) : (
        <span className="text-[11px] font-semibold uppercase text-stone-500">{p.state === "expired" ? t("Expired") : p.state === "upcoming" ? t("Soon") : t("Used")}</span>
      )}
    </li>
  );
}
