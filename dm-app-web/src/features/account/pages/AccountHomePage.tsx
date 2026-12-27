import { useState } from "react";
import { useSearchParams } from "react-router";
import { Check, CreditCard, Lock, Store, Trash2 } from "lucide-react";
import { toast } from "sonner";
import { ErrorState, LoadingBlock, Spinner } from "@/components/common/states";
import { Dialog, DialogContent, DialogDescription, DialogTitle } from "@/components/ui/dialog";
import { LANGUAGES, useI18n } from "@/i18n";
import { cn } from "@/lib/utils";
import { useCards, useRemoveCard, useUpdateMe } from "../api";
import { AccountHead, AccountMenuList } from "../components/AccountNav";
import { AccountHeader } from "../components/parts";
import { useDocumentTitle } from "../hooks";
import type { SavedCard } from "../types";
import { OrdersSection } from "./OrdersPage";

/**
 * /account (prototype account.js, section ""): on mobile the account menu; on desktop My Orders.
 * ?section=payment and ?section=language are the Payment Method and Language pages (no routes of their own).
 */
export default function AccountHomePage() {
  const { t } = useI18n();
  const [params] = useSearchParams();
  const section = params.get("section");
  useDocumentTitle(t(section === "payment" ? "Payment Method" : section === "language" ? "Language" : "My Account"));

  if (section === "payment")
    return (
      <>
        <AccountHeader title="Payment Method" />
        <PaymentSection />
      </>
    );
  if (section === "language")
    return (
      <>
        <AccountHeader title="Language" />
        <LanguageSection />
      </>
    );
  return (
    <>
      <div className="-mx-4 -mt-2 md:hidden">
        <AccountHead />
        <div className="mt-2">
          <AccountMenuList />
        </div>
      </div>
      <div className="hidden md:block">
        <AccountHeader title="My Orders" />
        <OrdersSection />
      </div>
    </>
  );
}

/** Saved cards + online banking (prototype account.js paymentSection). Cards are added on the iPay88 page. */
function PaymentSection() {
  const { t } = useI18n();
  const cards = useCards();
  const [removing, setRemoving] = useState<SavedCard | null>(null);
  return (
    <>
      {cards.isPending ? (
        <LoadingBlock />
      ) : cards.isError ? (
        <ErrorState error={cards.error} onRetry={() => void cards.refetch()} />
      ) : (
        <ul className="space-y-2">
          {cards.data.map((c) => (
            <li key={c.id} className="flex items-center justify-between gap-3 rounded-xl bg-white p-4 ring-1 ring-stone-100">
              <span className="flex items-center gap-3">
                <CreditCard className="size-5" />
                <span>
                  <span className="block text-sm font-semibold">{c.brand} •••• {c.last4}</span>
                  <span className="block text-xs text-stone-500">{t("Expires {exp}", { exp: c.exp })}{c.default ? ` · ${t("Default")}` : ""}</span>
                </span>
              </span>
              <button type="button" className="btn btn-ghost btn-sm text-rose-600 hover:bg-rose-50" onClick={() => setRemoving(c)} aria-label={t("Remove {brand} ending {last4}", { brand: c.brand, last4: c.last4 })}>
                <Trash2 className="size-4" />
              </button>
            </li>
          ))}
          <li className="flex items-center justify-between rounded-xl bg-white p-4 ring-1 ring-stone-100">
            <span className="flex items-center gap-3">
              <Store className="size-5" />
              <span>
                <span className="block text-sm font-semibold">{t("Online Banking (FPX)")}</span>
                <span className="block text-xs text-stone-500">{t("Choose your bank at payment")}</span>
              </span>
            </span>
          </li>
        </ul>
      )}
      <button
        type="button"
        onClick={() => toast.success(t("Cards are added on the iPay88 payment page."))}
        className="mt-3 w-full rounded-lg border border-dashed border-stone-300 py-2.5 text-sm font-semibold text-stone-600 hover:border-brand-600 hover:text-brand-700"
      >
        + {t("Add payment method")}
      </button>
      <p className="mt-3 flex items-center gap-2 text-xs text-stone-500">
        <Lock className="size-4" /> {t("Payments are processed securely by iPay88. DailyMarket never stores full card numbers.")}
      </p>
      {removing && <RemoveCardDialog card={removing} onClose={() => setRemoving(null)} />}
    </>
  );
}

function RemoveCardDialog({ card, onClose }: { card: SavedCard; onClose: () => void }) {
  const { t } = useI18n();
  const remove = useRemoveCard();
  return (
    <Dialog open onOpenChange={(o) => !o && !remove.isPending && onClose()}>
      <DialogContent className="max-w-sm">
        <DialogTitle>{t("Remove {brand} •••• {last4}?", { brand: card.brand, last4: card.last4 })}</DialogTitle>
        <DialogDescription>{t("You can add it again next time you pay by card.")}</DialogDescription>
        <div className="flex justify-end gap-2">
          <button type="button" className="btn btn-outline" onClick={onClose} disabled={remove.isPending}>{t("Cancel")}</button>
          <button
            type="button" className="btn btn-danger" disabled={remove.isPending}
            onClick={() => remove.mutate(card.id, { onSuccess: () => { toast.success(t("Card removed.")); onClose(); } })}
          >
            {remove.isPending && <Spinner className="text-white" />} {t("Remove card")}
          </button>
        </div>
      </DialogContent>
    </Dialog>
  );
}

/** ENG / 中文 / BM (prototype account.js languageSection). Saved on the account too, for e-mails and messages. */
function LanguageSection() {
  const { t, lang, setLang } = useI18n();
  const update = useUpdateMe();
  const choose = (id: (typeof LANGUAGES)[number]["id"]) => {
    setLang(id);
    update.mutate({ lang: id });
  };
  return (
    <div className="space-y-2" role="radiogroup" aria-label={t("Language")}>
      {LANGUAGES.map((l) => {
        const on = lang === l.id;
        return (
          <button
            key={l.id}
            type="button"
            role="radio"
            aria-checked={on}
            onClick={() => choose(l.id)}
            className={cn("flex w-full items-center justify-between rounded-xl bg-white p-4 text-sm font-semibold ring-1", on ? "ring-brand-600" : "ring-stone-100")}
          >
            <span>{l.flag} {l.label}</span>
            <span className={cn("flex size-5 items-center justify-center rounded-full", on ? "bg-brand-600 text-white" : "ring-1 ring-stone-300")}>
              {on && <Check className="size-3" />}
            </span>
          </button>
        );
      })}
    </div>
  );
}
