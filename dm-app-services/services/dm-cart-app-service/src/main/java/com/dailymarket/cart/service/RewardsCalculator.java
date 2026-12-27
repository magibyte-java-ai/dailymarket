package com.dailymarket.cart.service;

import com.dailymarket.cart.client.ClientModels.Balances;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Pure: how many points / how much wallet credit a cart can use (frontend pricing-rules.ts pointsRedeemable and
 * computeTotals, from the prototype):
 * <ul>
 *   <li>points from {@code minPointsToRedeem} (default 500), worth {@code pointValue} each, in whole ringgit, up to
 *       {@code maxRedeemRatio} of the items net (subtotal − coupon discount − promotions), also in whole ringgit;</li>
 *   <li>wallet: up to what is left to pay after points (items net + shipping + SST − points).</li>
 * </ul>
 */
public final class RewardsCalculator {

    public static final int DEFAULT_MIN_POINTS = 500;

    private RewardsCalculator() {}

    public record Rewards(int pointsUsed, BigDecimal pointsAmount, BigDecimal walletAmount) {
        public static final Rewards NONE = new Rewards(0, BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2));
    }

    /**
     * @param itemsNet    subtotal − discount − promoTotal (≥ 0)
     * @param totalBefore the total before points and wallet (items net + shipping + SST)
     */
    public static Rewards compute(Balances b, boolean usePoints, boolean useWallet, BigDecimal itemsNet, BigDecimal totalBefore) {
        if (b == null || totalBefore == null) return Rewards.NONE;
        BigDecimal pointsAmount = BigDecimal.ZERO;
        int points = 0;
        if (usePoints) {
            pointsAmount = redeemable(b, itemsNet == null ? BigDecimal.ZERO : itemsNet);
            if (pointsAmount.signum() > 0) points = pointsAmount.divide(b.pointValue(), 0, RoundingMode.HALF_UP).intValue();
        }
        BigDecimal beforeWallet = totalBefore.subtract(pointsAmount).max(BigDecimal.ZERO);
        BigDecimal wallet = BigDecimal.ZERO;
        if (useWallet && b.walletBalance() != null && b.walletBalance().signum() > 0) wallet = b.walletBalance().min(beforeWallet);
        return new Rewards(points, pointsAmount.setScale(2, RoundingMode.HALF_UP), wallet.setScale(2, RoundingMode.HALF_UP));
    }

    /** RM the points can cover on this order: min(⌊balance × pointValue⌋, ⌊itemsNet × maxRedeemRatio⌋), 0 below the minimum. */
    public static BigDecimal redeemable(Balances b, BigDecimal itemsNet) {
        if (usablePoints(b) == 0) return BigDecimal.ZERO;
        BigDecimal ratio = b.maxRedeemRatio() == null ? new BigDecimal("0.5") : b.maxRedeemRatio();
        BigDecimal byBalance = b.pointValue().multiply(BigDecimal.valueOf(b.pointsAvailable())).setScale(0, RoundingMode.FLOOR);
        BigDecimal byItems = itemsNet.multiply(ratio).setScale(0, RoundingMode.FLOOR);
        return byBalance.min(byItems).max(BigDecimal.ZERO);
    }

    public static int minPoints(Balances b) {
        return b == null || b.minPointsToRedeem() == null ? DEFAULT_MIN_POINTS : b.minPointsToRedeem();
    }

    /** Points the customer may spend at all (0 below the minimum). */
    public static int usablePoints(Balances b) {
        if (b == null || b.pointsAvailable() == null || b.pointValue() == null || b.pointValue().signum() <= 0) return 0;
        return b.pointsAvailable() >= minPoints(b) ? b.pointsAvailable() : 0;
    }

    /** Points worth whole ringgit (prototype "usable"): ⌊balance × value⌋ / value, 0 below the minimum. */
    public static int usableWholeRinggit(Balances b) {
        if (usablePoints(b) == 0) return 0;
        BigDecimal rm = b.pointValue().multiply(BigDecimal.valueOf(b.pointsAvailable())).setScale(0, RoundingMode.FLOOR);
        return Math.min(b.pointsAvailable(), rm.divide(b.pointValue(), 0, RoundingMode.FLOOR).intValue());
    }
}
