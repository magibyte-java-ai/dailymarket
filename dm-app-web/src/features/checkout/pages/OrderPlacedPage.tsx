import { useEffect } from "react";
import { Link, useParams } from "react-router";
import { Check } from "lucide-react";
import { useAuth } from "@/auth/AuthProvider";
import { EmptyState, LoadingBlock, ProductImage } from "@/components/common/states";
import { shortName } from "@/features/cart/types";
import { dayLabel } from "@/features/delivery/calendar";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { usePlacedOrder } from "../api";
import { METHOD_LABEL } from "../schema";



export default function OrderPlacedPage() {
  const { t, lang } = useI18n();
  const { orderId = "" } = useParams();
  const { isLoggedIn } = useAuth();
  const q = usePlacedOrder(orderId);
  useEffect(() => {
    document.title = `${t("Order placed")} | DailyMarket`;
  }, [t]);

  if (q.isLoading) return <LoadingBlock />;
  if (!q.data)
    return (
      <EmptyState
        title={t("Order not found")}
        text={t("We couldn't find order {id} in this browser. Track it with your order number and e-mail.", { id: orderId })}
        action={<Link to={`/track?order=${encodeURIComponent(orderId)}`} className="btn btn-primary">{t("Track order")}</Link>}
      />
    );

  const o = q.data;
  const f = o.fulfilment;
  const cod = o.payment.status === "cod_due";
  const unpaid = ["unpaid", "pending", "failed"].includes(o.payment.status);
  const a = f.address;
  const when = f.date ? `${dayLabel(f.date, lang)}${f.slot ? `, ${f.slot}` : ""}` : "";

  return (
    <div className="mx-auto max-w-2xl px-4 py-10">
      <div className="rounded-2xl border border-stone-200 p-6 text-center md:p-8">
        <div className="mx-auto flex size-14 items-center justify-center rounded-full bg-brand-600 text-white"><Check className="size-7" /></div>
        <h1 className="mt-3 text-2xl font-bold">{t("Thank you, {name}!", { name: o.contact.fullName.split(" ")[0] || t("there") })}</h1>
        <p className="mt-1 text-sm text-stone-600">
          {t("Order")} <strong className="text-foreground">{o.id}</strong>{" "}
          {cod
            ? t("is placed. Please pay the driver on delivery.")
            : unpaid
              ? t("is placed but not paid yet.")
              : t("is confirmed and paid.")}{" "}
          {t("A receipt has been sent to {email}.", { email: o.contact.email })}
        </p>
        {unpaid && <Link to={`/payment/${encodeURIComponent(o.id)}`} className="btn btn-deal mt-3">{t("Pay now")}</Link>}
        {!!o.pointsToEarn && <p className="mt-2 inline-block rounded-full bg-amber-50 px-3 py-1 text-xs font-semibold text-amber-800">⭐ {t("You'll earn {n} points when it's delivered", { n: o.pointsToEarn })}</p>}
        {!!o.hold && <p className="mt-2 text-xs text-muted-foreground">⚖️ {t("Items sold by weight: up to {x} is held and released after packing.", { x: formatRM(o.hold) })}</p>}

        <div className="mt-6 grid gap-3 text-left text-xs sm:grid-cols-2">
          <div className="rounded-xl bg-stone-50 p-4">
            <p className="text-sm font-semibold">{f.type === "pickup" ? t("Pick up at") : t("Delivering to")}</p>
            <p>{f.type === "pickup" ? <>{f.store?.name}<br />{f.store?.address}</> : a ? `${[a.line1, a.line2].filter(Boolean).join(", ")}, ${a.postcode} ${a.city}` : ""}</p>
          </div>
          <div className="rounded-xl bg-stone-50 p-4">
            <p className="text-sm font-semibold">{t(METHOD_LABEL[f.method] ?? f.method)}</p>
            <p>{f.zone ? <>{t("Zone")} {[f.zone.id, f.zone.name].filter(Boolean).join(" · ")}<br /></> : null}{when}</p>
            {f.type === "pickup" && o.tracking?.collectionCode && <p className="mt-1">{t("Collection code")}: <strong className="text-base">{o.tracking.collectionCode}</strong></p>}
          </div>
        </div>

        <ul className="mt-6 divide-y divide-stone-100 text-left text-sm">
          {o.items.map((i, n) => (
            <li key={`${i.productId}-${n}`} className="flex items-center justify-between gap-3 py-2">
              <span className="flex items-center gap-2">
                <ProductImage src={i.image} alt="" className="size-9 shrink-0 rounded bg-stone-50 text-xl" />
                <span>{shortName(i.name)} <span className="text-muted-foreground">({[i.variant, i.cut, ...(i.addons ?? [])].filter(Boolean).join(" · ")}) × {i.qty}</span></span>
              </span>
              <span className="shrink-0 tabular-nums">{formatRM(i.lineTotal)}</span>
            </li>
          ))}
          {o.totals.discount > 0 && <li className="flex justify-between py-2 text-brand-700"><span>{t("Discount")}{o.coupon ? ` (${o.coupon})` : ""}</span><span>−{formatRM(o.totals.discount)}</span></li>}
          {o.totals.promotions.map((p) => <li key={p.id} className="flex justify-between py-2 text-brand-700"><span>🔥 {p.name}</span><span>−{formatRM(p.amount)}</span></li>)}
          {o.totals.sst > 0 && <li className="flex justify-between py-2"><span>SST {Math.round((o.totals.taxRate ?? 0.05) * 100)}%</span><span>{formatRM(o.totals.sst)}</span></li>}
          {o.totals.pointsAmount > 0 && <li className="flex justify-between py-2 text-brand-700"><span>{t("Points used")}</span><span>−{formatRM(o.totals.pointsAmount)}</span></li>}
          {o.totals.walletAmount > 0 && <li className="flex justify-between py-2 text-brand-700"><span>{t("Wallet credit")}</span><span>−{formatRM(o.totals.walletAmount)}</span></li>}
          <li className="flex justify-between py-2"><span>{t("Delivery")}</span><span>{o.totals.shipping ? formatRM(o.totals.shipping) : t("Free")}</span></li>
          <li className="flex justify-between py-2 font-bold"><span>{cod ? t("Total to pay on delivery") : unpaid ? t("Total") : t("Total paid")}</span><span>{formatRM(o.totals.total)}</span></li>
        </ul>
        <div className="mt-6 flex flex-wrap justify-center gap-3">
          <Link to="/shop" className="btn btn-primary">{t("Keep shopping")}</Link>
          <Link to={`/track/${encodeURIComponent(o.id)}`} className="btn btn-outline">{t("Track order")}</Link>
          {isLoggedIn && <Link to="/account/orders" className="btn btn-outline">{t("My Orders")}</Link>}
        </div>
      </div>
    </div>
  );
}
