import { useEffect, useMemo, useRef, useState } from "react";
import { Link, useNavigate } from "react-router";
import { FormProvider, useForm, useWatch, type FieldErrors, type FieldPath } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { Check, ChevronLeft } from "lucide-react";
import { errorMessage, isApiError } from "@/api/errors";
import type { Fulfilment } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import { EmptyState, ErrorState, LoadingBlock, Spinner } from "@/components/common/states";
import { useAddresses, useMe, useSaveAddress, useSaveEinvoiceProfile } from "@/features/account/api";
import { useCart, useCartQuote } from "@/features/cart/api";
import { useShopperLocation } from "@/features/delivery/api";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { storage } from "@/lib/storage";
import { cn } from "@/lib/utils";
import { useCreateOrder, useValidateCheckout } from "../api";
import { DetailsStep } from "../components/DetailsStep";
import { OrderSummary } from "../components/OrderSummary";
import { ReviewStep } from "../components/ReviewStep";
import { checkoutSchema, emptyCheckout, formFieldFor, METHOD_LABEL, toFulfilment, type CheckoutValues } from "../schema";

const CONTACT_KEY = "dm.checkoutContact";
/** Payment choice, consent and marketing opt-in are remembered for the next order (prototype checkout prefs). */
const PREFS_KEY = "dm.checkoutPrefs";
type Prefs = Pick<CheckoutValues, "payment" | "consent" | "marketing">;
/** Business rules that point at one field. */
const REASON_FIELD: Record<string, FieldPath<CheckoutValues>> = { SLOT_FULL: "slot", DATE_UNAVAILABLE: "date", METHOD_UNAVAILABLE: "method", OUT_OF_AREA: "address.postcode", CONSENT_REQUIRED: "consent" };

/** Every error message in the form, in field order (for "Please fix the following"). */
function errorList(errors: FieldErrors): string[] {
  const out: string[] = [];
  const walk = (node: unknown) => {
    if (!node || typeof node !== "object") return;
    const n = node as Record<string, unknown>;
    if (typeof n.message === "string" && n.message) {
      out.push(n.message);
      return;
    }
    for (const [k, v] of Object.entries(n)) if (k !== "ref") walk(v);
  };
  walk(errors);
  return [...new Set(out)];
}

export default function CheckoutPage() {
  const { t } = useI18n();
  const { isAdmin } = useAuth();
  const cart = useCart();
  useEffect(() => {
    document.title = `${t("Checkout")} | DailyMarket`;
  }, [t]);

  if (isAdmin)
    return <div className="mx-auto max-w-3xl px-4 py-8"><EmptyState icon="🔒" title={t("Staff accounts can't place orders")} text={t("Log out of the back office and shop as a customer or guest.")} /></div>;
  if (cart.isLoading) return <LoadingBlock />;
  if (cart.isError && !cart.data) return <ErrorState error={cart.error} onRetry={() => void cart.refetch()} />;
  if (!cart.data?.lines.some((l) => l.selected))
    return (
      <div className="mx-auto max-w-3xl px-4 py-8">
        <h1 className="text-xl font-bold">{t("Checkout")}</h1>
        <div className="mt-4 rounded-2xl border border-dashed border-stone-300 bg-white p-10 text-center">
          <p className="text-lg font-semibold">{t("Nothing to check out")}</p>
          <p className="mt-1 text-stone-600">{t("Tick at least one item in your cart.")}</p>
          <Link to="/cart" className="btn btn-primary mt-4">{t("Go to cart")}</Link>
        </div>
      </div>
    );
  return (
    <div className="mx-auto max-w-6xl px-4 py-5">
      <CheckoutFlow />
    </div>
  );
}

function CheckoutFlow() {
  const { t } = useI18n();
  const navigate = useNavigate();
  const { user, isLoggedIn } = useAuth();
  const addresses = useAddresses();
  const me = useMe();
  const location = useShopperLocation();
  const validate = useValidateCheckout();
  const create = useCreateOrder();
  const saveAddress = useSaveAddress();
  const saveEinvoice = useSaveEinvoiceProfile();
  const [fulfilment, setFulfilment] = useState<Fulfilment | null>(null);
  const [banner, setBanner] = useState<string[]>([]);
  /** one Idempotency-Key per place-order attempt: kept across retries, renewed after a definite answer */
  const attemptKey = useRef(crypto.randomUUID());

  const defaults = useMemo<CheckoutValues>(() => {
    const v = emptyCheckout();
    const savedContact = storage.get<CheckoutValues["contact"] | null>(CONTACT_KEY, null);
    if (savedContact) v.contact = { ...v.contact, ...savedContact };
    if (user) v.contact = { ...v.contact, fullName: v.contact.fullName || user.name, email: v.contact.email || user.email, phone: v.contact.phone || user.phone };
    if (location) {
      v.address.postcode = location.postcode;
      v.address.city = location.area ?? "";
    }
    const prefs = storage.get<Partial<Prefs> | null>(PREFS_KEY, null);
    if (prefs) {
      v.payment = { ...v.payment, ...prefs.payment };
      v.consent = !!prefs.consent;
      v.marketing = !!prefs.marketing;
    }
    return v;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const form = useForm<CheckoutValues>({ resolver: zodResolver(checkoutSchema), defaultValues: defaults, mode: "onSubmit", reValidateMode: "onSubmit" });
  const { control, setValue, setError, getValues, clearErrors } = form;
  const [step, fulfil, addressId, typedPostcode, method, payment, consent, marketing, einvoiceOn] = useWatch({
    control,
    name: ["step", "fulfil", "addressId", "address.postcode", "method", "payment", "consent", "marketing", "einvoiceOn"],
  });

  // saved address: preselect the preferred one
  useEffect(() => {
    const list = addresses.data;
    if (list?.length && !getValues("addressId") && !form.formState.dirtyFields.addressId) {
      setValue("addressId", (list.find((a) => a.preferred) ?? list[0]).id);
    }
  }, [addresses.data, getValues, setValue, form.formState.dirtyFields.addressId]);

  // e-Invoice: the account's profile, else the contact's name and e-mail
  useEffect(() => {
    if (!einvoiceOn || getValues("einvoice.name") || getValues("einvoice.tin")) return;
    const p = me.data?.einvoiceProfile;
    const c = getValues("contact");
    setValue("einvoice", p ? { name: p.name, tin: p.tin, idNo: p.idNo ?? "", email: p.email, address: p.address ?? "", save: true } : { name: c.fullName, tin: "", idNo: "", email: c.email, address: "", save: true });
  }, [einvoiceOn, me.data, getValues, setValue]);

  // remember the payment choice and consents
  useEffect(() => {
    const prefs: Prefs = { payment, consent, marketing };
    storage.set(PREFS_KEY, prefs);
  }, [payment, consent, marketing]);

  // changing the fulfilment or the method clears the error box (prototype setFulfil / setMethod)
  useEffect(() => {
    setBanner([]);
    clearErrors();
  }, [fulfil, method, clearErrors]);

  const saved = addresses.data?.find((a) => a.id === addressId);
  const postcode = fulfil === "pickup" ? "" : (saved?.postcode ?? typedPostcode ?? "").trim();
  const quoteMethod = fulfil === "pickup" ? "pickup" : method;
  const quote = useCartQuote(postcode || null, quoteMethod);
  const totals = quote.data?.totals;

  const goToStep = (s: CheckoutValues["step"]) => {
    setValue("step", s);
    setBanner([]);
    clearErrors();
    window.scrollTo(0, 0);
  };

  /** ApiError → field errors and the "Please fix the following" box. */
  const showServerError = (e: unknown) => {
    if (!isApiError(e)) setBanner([errorMessage(e)]);
    else {
      const fields = Object.entries(e.fields);
      fields.forEach(([path, msg]) => setError(formFieldFor(path) as FieldPath<CheckoutValues>, { message: msg }));
      const field = REASON_FIELD[e.reason];
      if (field) setError(field, { message: e.message });
      if (step === "review" && fields.some(([p]) => !p.startsWith("einvoice") && !p.startsWith("payment") && !p.startsWith("consent"))) setValue("step", "details");
      setBanner(fields.length ? [...new Set(fields.map(([, m]) => m))] : [e.message]);
    }
    window.scrollTo({ top: 0, behavior: "smooth" });
  };

  const onSubmit = async (v: CheckoutValues) => {
    setBanner([]);
    const base = { fulfilment: toFulfilment(v), contact: { fullName: v.contact.fullName, email: v.contact.email, phone: v.contact.phone }, note: v.note };
    if (v.step === "details") {
      try {
        const res = await validate.mutateAsync(base);
        setFulfilment(res.fulfilment);
        if (v.contact.save) storage.set(CONTACT_KEY, { fullName: v.contact.fullName, email: v.contact.email, phone: v.contact.phone, save: true });
        else storage.remove(CONTACT_KEY);
        if (isLoggedIn && v.fulfil === "delivery" && !v.addressId && v.address.saveToBook) {
          saveAddress.mutate(
            { label: "My Address", fullName: v.contact.fullName, phone: v.contact.phone, line1: v.address.line1, line2: v.address.line2, city: v.address.city, state: v.address.state, postcode: v.address.postcode, preferred: true },
            { onSuccess: (a) => setValue("addressId", a.id) },
          );
        }
        goToStep("review");
      } catch (e) {
        showServerError(e);
      }
      return;
    }
    // review → place the order → iPay88 (or the confirmation for cash on delivery)
    try {
      const res = await create.mutateAsync({
        idempotencyKey: attemptKey.current,
        body: {
          ...base,
          payment: { type: v.payment.type, bank: v.payment.type === "fpx" ? v.payment.bank : undefined, wallet: v.payment.type === "ewallet" ? v.payment.wallet : undefined, cardId: v.payment.type === "card" ? v.payment.cardId : undefined },
          usePoints: quote.data?.usePoints,
          useWallet: quote.data?.useWallet,
          einvoice: v.einvoiceOn ? { name: v.einvoice.name, tin: v.einvoice.tin, idNo: v.einvoice.idNo || undefined, email: v.einvoice.email, address: v.einvoice.address || undefined, saveProfile: v.einvoice.save } : null,
          consent: { pdpa: v.consent, marketing: v.marketing },
          expectedTotal: totals?.total,
        },
      });
      attemptKey.current = crypto.randomUUID();
      if (v.einvoiceOn && v.einvoice.save && isLoggedIn)
        saveEinvoice.mutate({ name: v.einvoice.name, tin: v.einvoice.tin, idNo: v.einvoice.idNo || undefined, email: v.einvoice.email, address: v.einvoice.address || undefined });
      navigate(res.next === "pay" ? `/payment/${encodeURIComponent(res.order.id)}` : `/checkout/placed/${encodeURIComponent(res.order.id)}`, { replace: true });
    } catch (e) {
      // the server answered (4xx): this attempt is over, a retry is a new attempt. Network / 5xx: keep the key.
      if (isApiError(e) && e.status >= 400 && e.status < 500) attemptKey.current = crypto.randomUUID();
      if (isApiError(e) && e.reason === "PRICE_CHANGED") void quote.refetch();
      showServerError(e);
    }
  };

  const onInvalid = (errors: FieldErrors<CheckoutValues>) => {
    setBanner(errorList(errors));
    window.scrollTo({ top: 0, behavior: "smooth" });
  };

  const review = step === "review";
  const busy = validate.isPending || create.isPending;
  const submitLabel = review ? (payment.type === "cod" || (totals?.total ?? 1) <= 0 ? t("Place order") : t("Confirm & Pay Now")) : t("Continue to review");
  const back = review ? (
    <button type="button" onClick={() => goToStep("details")} className="flex items-center gap-1 text-sm font-semibold text-stone-600 hover:text-brand-700"><ChevronLeft className="size-4" /> {t("Back to delivery details")}</button>
  ) : (
    <Link to="/cart" className="flex items-center gap-1 text-sm font-semibold text-stone-600 hover:text-brand-700"><ChevronLeft className="size-4" /> {t("Back to cart")}</Link>
  );

  return (
    <FormProvider {...form}>
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold">{t("Checkout")}</h1>
          {review ? (
            <button type="button" onClick={() => goToStep("details")} className="mt-0.5 flex items-center gap-1 text-xs text-stone-600 hover:text-brand-700"><ChevronLeft className="size-3" /> {t("Back to delivery details")}</button>
          ) : (
            <Link to="/cart" className="mt-0.5 flex items-center gap-1 text-xs text-stone-600 hover:text-brand-700"><ChevronLeft className="size-3" /> {t("Back to cart")}</Link>
          )}
        </div>
        <Link to="/shop" className="btn btn-outline btn-sm">{t("Continue shopping")}</Link>
      </div>
      <div className="mt-3"><Steps review={review} onEdit={() => goToStep("details")} /></div>
      <p className="mt-2 text-xs text-stone-600 lg:hidden">
        {totals ? `${t("{n} items", { n: totals.itemCount })} · ${formatRM(totals.total)} · ` : ""}
        <button type="button" onClick={() => document.getElementById("co-summary")?.scrollIntoView({ behavior: "smooth", block: "start" })} className="font-semibold text-brand-700 underline">{t("View order")}</button>
      </p>

      <div className="mt-4 grid gap-6 lg:grid-cols-[1fr_22rem]">
        <section className="min-w-0 rounded-2xl md:border md:border-stone-200 md:p-5">
          {banner.length > 0 && (
            <div role="alert" className="mb-4 rounded-xl border border-rose-200 bg-rose-50 p-3 text-xs text-rose-700">
              <p className="font-semibold">{t("Please fix the following:")}</p>
              <ul className="ml-4 list-disc">{banner.map((b) => <li key={b}>{t(b)}</li>)}</ul>
            </div>
          )}
          <form noValidate onSubmit={form.handleSubmit(onSubmit, onInvalid)}>
            {review ? (
              <ReviewStep fulfilment={fulfilment} addresses={addresses.data} totals={totals} onEdit={() => goToStep("details")} />
            ) : (
              <DetailsStep addresses={addresses.data} isLoggedIn={isLoggedIn} postcode={postcode} />
            )}
            <div className="mt-6 flex flex-col-reverse items-center gap-3 sm:flex-row sm:justify-between">
              {back}
              <button className="btn btn-primary btn-lg btn-block sm:w-64" disabled={busy}>{busy ? <Spinner className="size-4 text-white" /> : submitLabel}</button>
            </div>
          </form>
        </section>
        <OrderSummary cart={quote.data} methodLabel={t(METHOD_LABEL[quoteMethod] ?? "Delivery")} loading={quote.isFetching} />
      </div>
    </FormProvider>
  );
}

/** Cart (link back) › Delivery details (click to edit from review) › Review & pay. */
function Steps({ review, onEdit }: { review: boolean; onEdit: () => void }) {
  const { t } = useI18n();
  const dot = (n: number, state: "done" | "now" | "next") => (
    <span className={cn("flex size-6 shrink-0 items-center justify-center rounded-full text-[11px] font-bold", state === "done" ? "bg-brand-600 text-white" : state === "now" ? "bg-white text-brand-700 ring-2 ring-brand-600" : "bg-stone-100 text-stone-500")}>
      {state === "done" ? <Check className="size-3.5" /> : n}
    </span>
  );
  const text = (s: string, state: "done" | "now" | "next") => (
    <span className={state === "now" ? "font-bold text-stone-900" : state === "done" ? "font-semibold text-brand-700" : "text-stone-500"}>{s}</span>
  );
  const sep = <li aria-hidden="true" className="h-px w-6 bg-stone-300 sm:w-10" />;
  return (
    <ol className="flex flex-wrap items-center gap-2 text-xs" aria-label={t("Checkout steps")}>
      <li><Link to="/cart" className="flex items-center gap-2 rounded-full pr-2 hover:bg-brand-50">{dot(1, "done")}{text(t("Cart"), "done")}</Link></li>
      {sep}
      {review ? (
        <li><button type="button" onClick={onEdit} className="flex items-center gap-2 rounded-full pr-2 hover:bg-brand-50">{dot(2, "done")}{text(t("Delivery details"), "done")}</button></li>
      ) : (
        <li className="flex items-center gap-2" aria-current="step">{dot(2, "now")}{text(t("Delivery details"), "now")}</li>
      )}
      {sep}
      <li className="flex items-center gap-2" aria-current={review ? "step" : undefined}>{dot(3, review ? "now" : "next")}{text(t("Review & pay"), review ? "now" : "next")}</li>
    </ol>
  );
}
