import { useRef, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router";
import { Check, ChevronRight, Minus, Pencil, Plus, Share2 } from "lucide-react";
import { toast } from "sonner";
import type { CartLine, OptionGroup } from "@/api/types";
import { useAuth } from "@/auth/AuthProvider";
import { useAddToCart, useCart, useUpdateCartLine } from "@/features/cart/api";
import { Stars } from "@/features/reviews/components/Stars";
import { WishlistButton } from "@/features/wishlist/components/WishlistButton";
import { useI18n } from "@/i18n";
import { formatRM } from "@/lib/format";
import { cn } from "@/lib/utils";
import { useAutoPromotions, useStockAlert } from "../api";
import {
  canBuy, compactSize, discountPct, firstInStock, initialSelection, isPicked, maxQty, pickOption, pricePer100g, promotionFor, selectionPrice, wasPrice, type Selection,
} from "../lib";
import type { ProductDetail } from "../types";

const optionPriceLabel = (price: number, free: string) => (price ? `+${formatRM(price)}` : free);

/**
 * Product page buy box (prototype catalog.js buyPanel): name, rating, price per 100 g, size picker, option groups
 * (single = Cutting Type and other "choose 1" groups; multi = optional add-ons), price summary, stock / promotion /
 * weight notes, quantity, Add to cart. With ?edit=<cart line key>&from=cart|checkout it edits that cart line instead
 * ("Update cart").
 */
export function BuyPanel({ product, onCutChange }: { product: ProductDetail; onCutChange?: (cut: string) => void }) {
  const [params] = useSearchParams();
  const editKey = params.get("edit");
  const { data: cart } = useCart();
  const line = editKey ? cart?.lines.find((l) => l.key === editKey && l.productId === product.id) : undefined;
  // a new line (or the cart arriving) starts the picks again from that line
  return <BuyPanelBody key={line?.key ?? "new"} product={product} line={line} from={params.get("from")} onCutChange={onCutChange} />;
}

function BuyPanelBody({ product: p, line, from, onCutChange }: { product: ProductDetail; line?: CartLine; from: string | null; onCutChange?: (cut: string) => void }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const [sel, setSel] = useState<Selection>(() =>
    line ? { variantId: line.variantId, cut: line.cut ?? "", addons: [...(line.addons ?? [])], qty: line.qty } : initialSelection(p),
  );
  const addToCart = useAddToCart();
  const updateLine = useUpdateCartLine();
  const { data: promos } = useAutoPromotions();
  const sizesRow = useRef<HTMLDivElement>(null);

  const { variant: v, unit, total } = selectionPrice(p, sel);
  const first = p.variants[0];
  const pct = discountPct(first?.price ?? p.price, p.compareAt);
  const anyStock = !!firstInStock(p);
  const per100 = first ? pricePer100g(first.price, first.grams) : null;
  const promo = promotionFor(promos, p);
  const free = t("Free");
  const back = from === "checkout" ? "/checkout" : "/cart";

  const pickVariant = (id: string) => {
    const next = p.variants.find((x) => x.id === id);
    if (!next) return;
    if (!canBuy(next)) {
      toast.error(t("Sorry, out of stock."));
      return;
    }
    setSel((s) => ({ ...s, variantId: id, qty: Math.min(s.qty, maxQty(next)) }));
  };
  const pick = (g: OptionGroup, label: string) => {
    setSel((s) => pickOption(s, g, label));
    if (g.id === "cutting") onCutChange?.(label);
  };
  const step = (d: number) => setSel((s) => ({ ...s, qty: Math.min(maxQty(v), Math.max(1, s.qty + d)) }));

  const add = () => {
    if (!canBuy(v)) {
      toast.error(t("Sorry, out of stock."));
      return;
    }
    addToCart.mutate(
      { productId: p.id, variantId: v.id, qty: sel.qty, cut: sel.cut || null, addons: sel.addons },
      { onSuccess: () => toast.success(t("Item added to cart!")) },
    );
  };
  const update = () => {
    if (!line || !v) return;
    if (!canBuy(v)) {
      toast.error(t("Sorry, out of stock."));
      return;
    }
    updateLine.mutate(
      { key: line.key, variantId: v.id, cut: sel.cut || null, addons: sel.addons, qty: sel.qty },
      {
        onSuccess: () => {
          toast.success(t("Cart updated."));
          navigate(back);
        },
      },
    );
  };

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h1 className="text-lg leading-snug font-bold md:text-xl">{p.name}</h1>
          <RatingBadge rating={p.rating ?? 0} count={p.reviewCount ?? 0} />
          {per100 != null && <p className="text-xs text-stone-500" data-testid="per100">{formatRM(per100)} / 100g</p>}
        </div>
        <div className="flex shrink-0 gap-1">
          <ShareButton productId={p.id} />
          <WishlistButton product={p} variant="plain" />
        </div>
      </div>

      <p className="mt-2 text-sm text-stone-600">
        {v?.label}
        {v?.grams ? "±" : ""}
      </p>
      <p className={cn("flex items-center gap-2 text-xl font-bold", pct && "text-brand-700")}>
        <span data-testid="variant-price">{formatRM(v?.price ?? p.price)}</span>
        {pct > 0 && v && (
          <>
            <span className="text-sm font-normal text-stone-400 line-through">{formatRM(wasPrice(p, v) ?? v.price)}</span>
            <span className="rounded-full bg-deal px-2 py-0.5 text-[11px] font-bold text-white">-{pct}%</span>
          </>
        )}
      </p>

      {!!p.tags?.length && (
        <ul className="mt-3 flex flex-wrap gap-1.5" aria-label={t("Tags")}>
          {p.tags.map((tg) => (
            <li key={tg} className="rounded-md border border-stone-200 px-2 py-0.5 text-[11px] text-stone-600">{t(tg)}</li>
          ))}
        </ul>
      )}

      {line && (
        <div className="mt-3 flex items-center justify-between gap-2 rounded-lg bg-brand-50 px-3 py-2 text-xs text-brand-800" role="status">
          <span>
            <Pencil className="mr-1 inline size-3.5" aria-hidden="true" />
            {t("Editing an item in your cart. Change the options, then")} <strong>{t("Update cart")}</strong>.
          </span>
          <Link to={back} className="shrink-0 font-semibold underline">{t("Cancel")}</Link>
        </div>
      )}

      <hr className="mt-4 border-stone-100" />

      {/* sizes */}
      <div className="mt-4">
        <p className="text-sm font-semibold" id={`sizes-${p.id}`}>{t("Select Size")}</p>
        <div className="relative mt-2">
          <div ref={sizesRow} className="no-scrollbar flex gap-2 overflow-x-auto scroll-smooth pr-8" role="radiogroup" aria-labelledby={`sizes-${p.id}`}>
            {p.variants.map((x) => {
              const on = x.id === v?.id;
              const out = !canBuy(x);
              const was = wasPrice(p, x);
              return (
                <button
                  key={x.id}
                  type="button"
                  role="radio"
                  aria-checked={on}
                  aria-disabled={out || undefined}
                  onClick={() => pickVariant(x.id)}
                  className={cn(
                    "flex min-w-[5.25rem] shrink-0 flex-col items-center rounded-lg border px-2 py-1.5 text-center",
                    on ? "border-brand-600 bg-brand-50 ring-1 ring-brand-600" : out ? "border-stone-200 text-stone-300" : "border-stone-300 hover:border-brand-600",
                  )}
                >
                  <span className="text-xs font-semibold">{compactSize(x.label)}</span>
                  <span className={cn("text-[11px]", out ? "line-through" : pct ? "text-brand-700" : "text-stone-600")}>{formatRM(x.price)}</span>
                  {was != null && !out && <span className="text-[10px] text-stone-400 line-through">{formatRM(was)}</span>}
                </button>
              );
            })}
          </div>
          {p.variants.length > 4 && (
            <button
              type="button"
              onClick={() => sizesRow.current?.scrollBy({ left: sizesRow.current.clientWidth * 0.8, behavior: "smooth" })}
              aria-label={t("More sizes")}
              className="absolute top-1/2 right-0 flex size-7 -translate-y-1/2 items-center justify-center rounded-full border border-stone-200 bg-white shadow"
            >
              <ChevronRight className="size-4" />
            </button>
          )}
        </div>
        {p.variants.length > 4 && (
          <p className="mt-1 text-[11px] text-stone-500">
            {p.variants.length} {t("options")}
            {v?.grams ? ` · ${t("50 g steps")}` : ""}
          </p>
        )}
      </div>

      {/* option groups */}
      {p.optionGroups.filter((g) => g.choices.length).map((g) => {
        const single = g.type === "single";
        const labelId = `og-${p.id}-${g.id}`;
        return (
          <div key={g.id} className="mt-4">
            <p className="flex items-baseline justify-between text-sm font-semibold" id={labelId}>
              {t(g.label)}
              <span className="text-[11px] font-normal text-stone-500">{single ? t("Choose 1") : t("Optional")}</span>
            </p>
            <div className="mt-2 flex flex-wrap gap-2" role={single ? "radiogroup" : "group"} aria-labelledby={labelId}>
              {g.choices.map((c) => {
                const on = isPicked(sel, g, c.label);
                return (
                  <button
                    key={c.label}
                    type="button"
                    role={single ? "radio" : "checkbox"}
                    aria-checked={on}
                    onClick={() => pick(g, c.label)}
                    className={cn(
                      "flex min-w-[6.5rem] items-center justify-between gap-2 rounded-lg border px-3 py-1.5 text-left text-xs",
                      on ? "border-brand-600 bg-brand-50 text-brand-700 ring-1 ring-brand-600" : "border-stone-300 hover:border-brand-600",
                    )}
                  >
                    <span className="flex items-center gap-1.5">
                      {!single && (
                        <span className={cn("flex size-3.5 shrink-0 items-center justify-center rounded", on ? "bg-brand-600 text-white" : "ring-1 ring-stone-400")}>
                          {on && <Check className="size-2.5" />}
                        </span>
                      )}
                      <span className="font-semibold">{t(c.label)}</span>
                    </span>
                    <span className={c.price ? "text-stone-600" : "text-emerald-700"}>{optionPriceLabel(c.price, free)}</span>
                  </button>
                );
              })}
            </div>
          </div>
        );
      })}

      {/* price summary */}
      {p.optionGroups.length > 0 && v && (
        <div className="mt-4 rounded-lg bg-stone-50 px-3 py-2 text-xs text-stone-600" aria-live="polite">
          <div className="flex justify-between"><span>{v.label}</span><span>{formatRM(v.price)}</span></div>
          {[sel.cut, ...sel.addons].filter(Boolean).map((o) => {
            const price = p.optionGroups.flatMap((g) => g.choices).find((c) => c.label === o)?.price ?? 0;
            return <div key={o} className="flex justify-between"><span>{t(o)}</span><span>{optionPriceLabel(price, free)}</span></div>;
          })}
          <div className="mt-1 flex justify-between border-t border-stone-200 pt-1 font-semibold text-stone-900">
            <span>{t("Price per item")}</span>
            <span data-testid="unit-price">{formatRM(unit)}</span>
          </div>
          {sel.qty > 1 && (
            <div className="flex justify-between font-semibold text-brand-700">
              <span>× {sel.qty}</span>
              <span data-testid="total-price">{formatRM(total)}</span>
            </div>
          )}
        </div>
      )}

      {/* stock, promotion and weight notes (prototype customer-ext.js stockBlock) */}
      {!anyStock ? (
        <StockAlertBox productId={p.id} subscribed={!!p.stockAlert} />
      ) : (
        <>
          {v && (v.stock ?? 0) > 0 && (v.stock ?? 0) <= 5 && <p className="mt-2 text-xs font-semibold text-amber-700">{t("Only {n} left in this size", { n: v.stock ?? 0 })}</p>}
          {promo && <p className="mt-2 rounded-lg bg-deal-50 px-3 py-2 text-xs font-semibold text-deal">🔥 {promo.name} · {t("applied automatically in your cart")}</p>}
          {v?.grams ? (
            <p className="mt-2 rounded-lg bg-sky-50 px-3 py-2 text-[11px] text-sky-900">
              ⚖️ {t("Sold by weight: you pay for the actual weight packed (±10%). Any difference is refunded or taken from a small hold.")}
            </p>
          ) : null}
        </>
      )}

      {/* quantity + add */}
      <div className="sticky bottom-16 z-10 -mx-5 mt-5 flex items-center gap-3 border-t border-stone-100 bg-white px-5 py-3 md:static md:mx-0 md:border-0 md:px-0 md:py-0">
        <div className="flex items-center gap-1" role="group" aria-label={t("Quantity")}>
          <button type="button" onClick={() => step(-1)} disabled={sel.qty <= 1} aria-label={t("Decrease quantity")} className="flex size-8 items-center justify-center rounded-full border border-stone-300 disabled:opacity-40">
            <Minus className="size-4" />
          </button>
          <span className="w-8 text-center font-semibold" aria-live="polite" data-testid="qty">{sel.qty}</span>
          <button type="button" onClick={() => step(1)} disabled={sel.qty >= maxQty(v)} aria-label={t("Increase quantity")} className="flex size-8 items-center justify-center rounded-full border border-stone-300 disabled:opacity-40">
            <Plus className="size-4" />
          </button>
        </div>
        {line ? (
          <button type="button" onClick={update} disabled={updateLine.isPending} className="btn btn-primary ml-auto flex-1 md:max-w-[12rem]">
            {t("Update cart")}
          </button>
        ) : (
          <button
            type="button"
            onClick={add}
            disabled={addToCart.isPending}
            aria-disabled={!anyStock || undefined}
            className={cn("btn btn-primary ml-auto flex-1 md:max-w-[12rem]", !anyStock && "opacity-60")}
          >
            {t("Add to cart")}
          </button>
        )}
      </div>
    </div>
  );
}

/** "★ 4.7 (12 reviews)" next to the name (prototype reviews.js badge); "Be the first to review" when there are none. */
function RatingBadge({ rating, count }: { rating: number; count: number }) {
  const { t } = useI18n();
  const { pathname } = useLocation();
  if (!count) {
    return (
      <Link to={`${pathname}?review=1`} className="mt-1 inline-block text-xs font-semibold text-brand-700 hover:underline">
        {t("Be the first to review")}
      </Link>
    );
  }
  return (
    <button
      type="button"
      onClick={() => document.getElementById("reviews")?.scrollIntoView({ behavior: "smooth", block: "start" })}
      className="mt-1 inline-flex items-center gap-1.5 text-xs text-stone-600 hover:text-brand-700"
    >
      <Stars value={rating} className="size-3.5" />
      <strong className="text-stone-900">{rating.toFixed(1)}</strong> ({count === 1 ? t("1 review") : t("{n} reviews", { n: count })})
    </button>
  );
}

/** Copies the product link (prototype "share"). */
function ShareButton({ productId }: { productId: string }) {
  const { t } = useI18n();
  const share = async () => {
    const url = `${window.location.origin}/product/${encodeURIComponent(productId)}`;
    try {
      await navigator.clipboard.writeText(url);
      toast.success(t("Product link copied."));
    } catch {
      toast(`${t("Copy this link:")} ${url}`);
    }
  };
  return (
    <button type="button" onClick={() => void share()} aria-label={t("Share")} className="flex size-8 items-center justify-center rounded-full text-stone-600 hover:bg-stone-100">
      <Share2 className="size-4" />
    </button>
  );
}

/** Out of stock: "Notify me when available" (customers; guests log in first). */
function StockAlertBox({ productId, subscribed }: { productId: string; subscribed: boolean }) {
  const { t } = useI18n();
  const navigate = useNavigate();
  const { pathname, search } = useLocation();
  const alert = useStockAlert(productId);
  const { isLoggedIn, isAdmin } = useAuth();
  const onClick = () => {
    if (!isLoggedIn || isAdmin) {
      navigate(`/login?next=${encodeURIComponent(pathname + search)}`);
      return;
    }
    alert.mutate(!subscribed, {
      onSuccess: (on) => toast.success(on ? t("We'll let you know when it's back.") : t("Alert canceled.")),
    });
  };
  return (
    <div className="mt-4 rounded-xl bg-stone-50 p-3 text-sm">
      <p className="font-semibold text-stone-800">{t("Out of stock")}</p>
      <p className="text-xs text-stone-600">{t("We'll tell you as soon as it's back.")}</p>
      <button type="button" onClick={onClick} disabled={alert.isPending} className={cn("btn btn-sm mt-2", subscribed ? "btn-outline" : "btn-secondary")}>
        {subscribed ? `✓ ${t("We'll notify you · Cancel")}` : `🔔 ${t("Notify me when available")}`}
      </button>
    </div>
  );
}
