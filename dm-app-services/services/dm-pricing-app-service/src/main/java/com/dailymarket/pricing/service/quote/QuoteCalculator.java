package com.dailymarket.pricing.service.quote;

import com.dailymarket.pricing.domain.DiscountType;
import com.dailymarket.pricing.domain.PromotionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure totals engine (no I/O, no clock). Same rules and numbers as the storefront contract
 * ({@code dm-app-web/src/mocks/handlers/pricing-rules.ts computeTotals}, ported from the prototype's getTotals):
 * <ol>
 *   <li>{@code subtotal} = Σ line totals.</li>
 *   <li>Coupon (already validated, minimum spend included): percent of the subtotal, a fixed amount capped at the
 *       subtotal (both optionally capped at {@code maxDiscount}), or free delivery (discount 0, see shipping).</li>
 *   <li>Automatic promotions, each independent of the others, in priority order (then the order given). A promotion matches a line when the
 *       line's product is listed <em>or</em> its category is the promotion's category. {@code percent}: % of the
 *       matching lines; {@code bxgy}: per matching line, ⌊qty / (buy + get)⌋ × get units free; {@code threshold}:
 *       {@code amountOff} once the whole subtotal reaches {@code minSpend}.</li>
 *   <li>Shipping: {@code null} when no delivery method is chosen yet. Otherwise the base fee, which becomes 0 when
 *       the items net (subtotal − coupon discount) is 0 or reaches {@code freeOver} (shippingSaved stays 0, as in the
 *       prototype); a free-delivery coupon makes a remaining fee 0 and reports it in {@code shippingSaved}.</li>
 *   <li>SST: the tax-class rate on the line totals of taxable lines (fresh food is exempt).</li>
 *   <li>{@code total = subtotal − discount − promoTotal + shipping + sst − pointsAmount − walletAmount}, never below 0
 *       (and items never below 0).</li>
 * </ol>
 * All money is rounded half-up to 2 decimals.
 */
public final class QuoteCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    public static final String SST = "sst";

    public record Line(Long productId, Long categoryId, String taxClass, int quantity, BigDecimal lineTotal) {}

    public record Promo(String id, String name, PromotionType type, BigDecimal percentOff, BigDecimal amountOff,
                        BigDecimal minSpend, Integer buy, Integer get, Long categoryId, Set<Long> productIds, int priority) {}

    public record Coupon(String code, DiscountType type, BigDecimal value, BigDecimal maxDiscount) {}

    /**
     * @param shipping base delivery fee of the chosen method before free-delivery rules, or null (not chosen yet)
     * @param freeOver free-delivery threshold of that method (null = never free by amount); when null the
     *                 {@code shipping} fee is used as given
     */
    public record Input(List<Line> lines, List<Promo> promotions, Coupon coupon, Map<String, BigDecimal> taxRatePercents,
                        BigDecimal shipping, int pointsUsed, BigDecimal pointsAmount, BigDecimal walletAmount,
                        BigDecimal freeOver) {

        public Input(List<Line> lines, List<Promo> promotions, Coupon coupon, Map<String, BigDecimal> taxRatePercents,
                     BigDecimal shipping, int pointsUsed, BigDecimal pointsAmount, BigDecimal walletAmount) {
            this(lines, promotions, coupon, taxRatePercents, shipping, pointsUsed, pointsAmount, walletAmount, null);
        }
    }

    public record AppliedPromotion(String id, String name, BigDecimal amount) {}

    /** {@code couponApplied}: the coupon gave a discount or free delivery. */
    public record Result(BigDecimal subtotal, BigDecimal discount, List<AppliedPromotion> promotions, BigDecimal promoTotal,
                         BigDecimal shipping, BigDecimal shippingSaved, BigDecimal sst, BigDecimal taxRate,
                         int pointsUsed, BigDecimal pointsAmount, BigDecimal walletAmount, BigDecimal total,
                         boolean couponApplied) {}

    public Result calculate(Input in) {
        List<Line> lines = in.lines() == null ? List.of() : in.lines();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (Line l : lines) subtotal = subtotal.add(money(l.lineTotal()));

        // ---- coupon
        BigDecimal discount = BigDecimal.ZERO;
        boolean freeShipCoupon = false;
        Coupon c = in.coupon();
        if (c != null && c.type() != null && subtotal.signum() > 0) {
            switch (c.type()) {
                case PERCENT -> discount = round(subtotal.multiply(nz(c.value())).divide(HUNDRED));
                case FIXED -> discount = money(nz(c.value()).min(subtotal));
                case FREESHIP -> freeShipCoupon = true;
            }
            if (c.maxDiscount() != null && c.maxDiscount().signum() > 0) discount = discount.min(money(c.maxDiscount()));
        }
        BigDecimal net = subtotal.subtract(discount);

        // ---- automatic promotions (independent of each other and of the coupon)
        List<AppliedPromotion> applied = new ArrayList<>();
        List<Promo> promos = new ArrayList<>(in.promotions() == null ? List.of() : in.promotions());
        promos.sort(Comparator.comparingInt(Promo::priority));   // stable: same priority keeps the given (creation) order
        for (Promo p : promos) {
            BigDecimal amount = BigDecimal.ZERO;
            switch (p.type()) {
                case PERCENT -> {
                    if (p.percentOff() == null) break;
                    BigDecimal base = BigDecimal.ZERO;
                    for (Line l : lines) if (targets(p, l)) base = base.add(money(l.lineTotal()));
                    amount = base.multiply(p.percentOff()).divide(HUNDRED);
                }
                case BXGY -> {
                    int buy = p.buy() == null ? 1 : p.buy();
                    int get = p.get() == null ? 1 : p.get();
                    if (buy <= 0 || get <= 0) break;
                    for (Line l : lines) {
                        if (!targets(p, l) || l.quantity() <= 0) continue;
                        int free = (l.quantity() / (buy + get)) * get;
                        if (free == 0) continue;
                        BigDecimal unit = money(l.lineTotal()).divide(BigDecimal.valueOf(l.quantity()), 6, RoundingMode.HALF_UP);
                        amount = amount.add(unit.multiply(BigDecimal.valueOf(free)));
                    }
                }
                case THRESHOLD -> {
                    if (p.amountOff() != null && subtotal.signum() > 0 && subtotal.compareTo(nz(p.minSpend())) >= 0) {
                        amount = p.amountOff();
                    }
                }
            }
            amount = round(amount);
            if (amount.signum() > 0) applied.add(new AppliedPromotion(p.id(), p.name(), amount));
        }
        BigDecimal promoTotal = applied.stream().map(AppliedPromotion::amount).reduce(BigDecimal.ZERO, BigDecimal::add);

        // ---- delivery
        BigDecimal shipping = null;
        BigDecimal shippingSaved = BigDecimal.ZERO;
        if (in.shipping() != null) {
            BigDecimal fee = money(in.shipping());
            if (net.signum() <= 0) fee = BigDecimal.ZERO;
            else if (in.freeOver() != null && net.compareTo(in.freeOver()) >= 0) fee = BigDecimal.ZERO;
            if (freeShipCoupon && fee.signum() > 0) {
                shippingSaved = fee;
                shipping = BigDecimal.ZERO;
            } else {
                shipping = fee;
            }
            shipping = money(shipping);
        }

        // ---- SST on the taxable lines
        Map<String, BigDecimal> rates = in.taxRatePercents() == null ? Map.of() : in.taxRatePercents();
        BigDecimal sstRaw = BigDecimal.ZERO;
        for (Line l : lines) {
            String cls = l.taxClass() == null ? "exempt" : l.taxClass();
            BigDecimal rate = rates.getOrDefault(cls, BigDecimal.ZERO);
            if (rate.signum() != 0) sstRaw = sstRaw.add(money(l.lineTotal()).multiply(rate).divide(HUNDRED));
        }
        BigDecimal sst = round(sstRaw);
        BigDecimal taxRate = rates.getOrDefault(SST, BigDecimal.ZERO).divide(HUNDRED, 4, RoundingMode.HALF_UP);

        BigDecimal itemsNet = subtotal.subtract(discount).subtract(promoTotal).max(BigDecimal.ZERO);
        BigDecimal points = money(in.pointsAmount());
        BigDecimal wallet = money(in.walletAmount());
        BigDecimal total = itemsNet.add(shipping == null ? BigDecimal.ZERO : shipping).add(sst)
                .subtract(points).subtract(wallet).max(BigDecimal.ZERO);

        boolean couponApplied = c != null && subtotal.signum() > 0 && (discount.signum() > 0 || freeShipCoupon);
        return new Result(money(subtotal), money(discount), List.copyOf(applied), money(promoTotal), shipping,
                money(shippingSaved), sst, taxRate, Math.max(0, in.pointsUsed()), points, wallet, money(total), couponApplied);
    }

    /** The line's product is listed, or its category is the promotion's category. */
    static boolean targets(Promo p, Line l) {
        if (p.productIds() != null && l.productId() != null && p.productIds().contains(l.productId())) return true;
        return p.categoryId() != null && p.categoryId().equals(l.categoryId());
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal money(BigDecimal v) {
        return nz(v).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal round(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }
}
