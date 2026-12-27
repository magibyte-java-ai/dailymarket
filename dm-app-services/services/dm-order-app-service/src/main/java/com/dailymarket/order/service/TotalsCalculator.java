package com.dailymarket.order.service;

import com.dailymarket.order.client.LoyaltyClient.Balances;
import com.dailymarket.order.client.PricingClient.QuoteResponse;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Checkout money rules (pure functions, unit-tested):
 * <ul>
 *   <li>chk_orders_total: {@code total = subtotal − coupon − promotions + shipping − shippingDiscount + sst − points − wallet};</li>
 *   <li>weight hold: {@code weightHoldRate} × the weighed lines (authorised, not charged);</li>
 *   <li>points to earn: floor(total) × points per RM;</li>
 *   <li>points redemption: at least the minimum, at most {@code maxRedeemRatio} of the subtotal.</li>
 * </ul>
 */
public final class TotalsCalculator {

    private TotalsCalculator() {}

    /** The amounts stored on orders, already checked against chk_orders_total. */
    public record Breakdown(BigDecimal subtotal, BigDecimal couponDiscount, BigDecimal promotionDiscount,
                            BigDecimal shipping, BigDecimal shippingDiscount, BigDecimal sst, int pointsUsed,
                            BigDecimal pointsAmount, BigDecimal walletAmount, BigDecimal total) {

        public BigDecimal formulaTotal() {
            return Money.of(subtotal.subtract(couponDiscount).subtract(promotionDiscount).add(shipping)
                    .subtract(shippingDiscount).add(sst).subtract(pointsAmount).subtract(walletAmount));
        }
    }

    public record PointsRedemption(int points, BigDecimal amount) {
        public static final PointsRedemption NONE = new PointsRedemption(0, Money.ZERO);
    }

    public record WeighedLine(BigDecimal lineTotal, boolean weighed) {}

    public static BigDecimal weightHold(List<WeighedLine> lines, BigDecimal rate) {
        BigDecimal weighed = lines.stream().filter(WeighedLine::weighed).map(WeighedLine::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return Money.of(weighed.multiply(rate));
    }

    public static int pointsToEarn(BigDecimal total, int pointsPerRinggit) {
        if (total == null || total.signum() <= 0) return 0;
        return total.setScale(0, RoundingMode.FLOOR).intValueExact() * pointsPerRinggit;
    }

    public static PointsRedemption redeemPoints(Balances b, BigDecimal subtotal, boolean usePoints) {
        if (!usePoints || b == null || b.pointValue() == null || b.pointValue().signum() <= 0) return PointsRedemption.NONE;
        if (b.pointsAvailable() <= 0 || b.pointsAvailable() < b.minPointsToRedeem()) return PointsRedemption.NONE;
        BigDecimal ratio = b.maxRedeemRatio() == null ? BigDecimal.ONE : b.maxRedeemRatio();
        BigDecimal maxAmount = subtotal.multiply(ratio);
        int maxByAmount = maxAmount.divide(b.pointValue(), 0, RoundingMode.FLOOR).intValue();
        int points = Math.min(b.pointsAvailable(), maxByAmount);
        if (points <= 0 || points < b.minPointsToRedeem()) return PointsRedemption.NONE;
        return new PointsRedemption(points, Money.of(b.pointValue().multiply(BigDecimal.valueOf(points))));
    }

    /** The most wallet credit that may be applied: the balance, but never more than what is left to pay. */
    public static BigDecimal walletCap(Balances b, boolean useWallet, BigDecimal subtotal, BigDecimal shipping, BigDecimal pointsAmount) {
        if (!useWallet || b == null || b.walletBalance() == null || b.walletBalance().signum() <= 0) return Money.ZERO;
        BigDecimal left = Money.max0(subtotal.add(shipping).subtract(pointsAmount));
        return Money.of(Money.min(b.walletBalance(), left));
    }

    /**
     * Turns the pricing quote into stored totals. Pricing clamps the total at 0; when that happens the wallet
     * (then points) part is reduced so the stored figures still satisfy chk_orders_total. Any other mismatch means
     * the quote can't be trusted, and we refuse to place an order on it (503).
     */
    public static Breakdown fromQuote(QuoteResponse q) {
        BigDecimal subtotal = Money.of(q.subtotal());
        BigDecimal coupon = Money.of(q.discount());
        BigDecimal promo = Money.of(q.promoTotal());
        BigDecimal shipping = Money.of(q.shipping());
        BigDecimal sst = Money.of(q.sst());
        int pointsUsed = q.pointsUsed() == null ? 0 : q.pointsUsed();
        BigDecimal points = Money.of(q.pointsAmount());
        BigDecimal wallet = Money.of(q.walletAmount());
        BigDecimal total = Money.of(q.total());
        if (q.subtotal() == null || q.total() == null || subtotal.signum() < 0 || total.signum() < 0
                || coupon.signum() < 0 || promo.signum() < 0 || shipping.signum() < 0 || sst.signum() < 0
                || points.signum() < 0 || wallet.signum() < 0) {
            throw inconsistent();
        }
        Breakdown b = new Breakdown(subtotal, coupon, promo, shipping, Money.ZERO, sst, pointsUsed, points, wallet, total);
        BigDecimal formula = b.formulaTotal();
        if (formula.compareTo(total) == 0) return b;
        if (total.signum() == 0 && formula.signum() < 0) {
            BigDecimal excess = formula.negate();
            BigDecimal walletCut = Money.min(wallet, excess);
            wallet = wallet.subtract(walletCut);
            excess = excess.subtract(walletCut);
            points = points.subtract(Money.min(points, excess));
            b = new Breakdown(subtotal, coupon, promo, shipping, Money.ZERO, sst, pointsUsed, Money.of(points), Money.of(wallet), total);
            if (b.formulaTotal().compareTo(total) == 0) return b;
        }
        throw inconsistent();
    }

    private static ApiException inconsistent() {
        return new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "PRICING_INCONSISTENT",
                "We couldn't confirm the prices for your order. Please try again.");
    }
}
