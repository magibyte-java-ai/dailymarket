package com.dailymarket.cart.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.cart.client.ClientModels.Balances;
import com.dailymarket.cart.domain.CartData;
import com.dailymarket.cart.domain.CartLine;
import com.dailymarket.cart.domain.CartMeta;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pure rules: line keys, guest → customer merge, rewards. */
class CartRulesTest {

    private static CartLine line(String product, String variant, String cut, String addons, int qty) {
        return new CartLine(product, 1L, variant, 1L, cut, addons, qty, true, "similar", Instant.parse("2026-11-28T00:00:00Z"));
    }

    @Test
    void lineKeysSortAddons() {
        assertThat(CartLine.key("wild-grouper", "500g", "fillet", List.of("vacuum-pack", "ice"))).isEqualTo("wild-grouper|500g|fillet|ice,vacuum-pack");
        assertThat(CartLine.key("sea-bass", "small", null, List.of())).isEqualTo("sea-bass|small||");
        assertThat(line("a", "v", null, "y,x", 1).addonList()).containsExactly("y", "x");
    }

    @Test
    void mergeAddsQuantitiesCappedAndKeepsTheCustomersCoupon() {
        CartData guest = new CartData("g-1", CartMeta.EMPTY.withCoupon("FRESH5"),
                List.of(line("sea-bass", "small", null, null, 4), line("tiger-prawns", "500g-pack", null, null, 1)), true);
        CartData customer = new CartData("c-1", new CartMeta(1L, "SAVE10", "call", true, null, null, null),
                List.of(line("sea-bass", "small", null, null, 8)), true);
        CartMerger.Result r = CartMerger.merge(guest, customer, 1L, 10);
        assertThat(r.lines()).extracting(l -> l.product() + "=" + l.qty()).containsExactly("sea-bass=10", "tiger-prawns=1");
        assertThat(r.meta().couponCode()).isEqualTo("SAVE10");
        assertThat(r.meta().subDefault()).isEqualTo("call");
        assertThat(r.meta().customerId()).isEqualTo(1L);
    }

    @Test
    void mergeIntoAnEmptyCustomerCartTakesTheGuestMeta() {
        CartData guest = new CartData("g-1", CartMeta.EMPTY.withCoupon("FRESH5").withSubDefault("refund"), List.of(line("a", "b", null, null, 1)), true);
        CartMerger.Result r = CartMerger.merge(guest, CartData.empty("c-2"), 2L, 10);
        assertThat(r.meta().couponCode()).isEqualTo("FRESH5");
        assertThat(r.meta().subDefault()).isEqualTo("refund");
        assertThat(r.meta().customerId()).isEqualTo(2L);
    }

    private static Balances balances(int points, String wallet) {
        return new Balances(new BigDecimal(wallet), points, new BigDecimal("0.01"), 500, new BigDecimal("0.5"));
    }

    /** pricing-rules.test.ts: "follows total = …" (1000 points = RM10, under 50% of the items; wallet RM5). */
    @Test
    void pointsAreWholeRinggitAndTheWalletCoversTheRest() {
        var r = RewardsCalculator.compute(balances(1000, "5"), true, true, new BigDecimal("76.50"), new BigDecimal("85.50"));
        assertThat(r.pointsUsed()).isEqualTo(1000);
        assertThat(r.pointsAmount()).isEqualByComparingTo("10.00");
        assertThat(r.walletAmount()).isEqualByComparingTo("5.00");
        // 1240 points are worth RM12.40, but only whole ringgit is redeemed
        var whole = RewardsCalculator.compute(balances(1240, "0"), true, false, new BigDecimal("100"), new BigDecimal("100"));
        assertThat(whole.pointsAmount()).isEqualByComparingTo("12.00");
        assertThat(whole.pointsUsed()).isEqualTo(1200);
    }

    /** "caps points at half the items and the wallet at what is left to pay". */
    @Test
    void pointsCappedAtHalfTheItemsAndWalletAtWhatIsLeft() {
        var r = RewardsCalculator.compute(balances(50_000, "100"), true, true, new BigDecimal("20"), new BigDecimal("20"));
        assertThat(r.pointsAmount()).isEqualByComparingTo("10.00");
        assertThat(r.walletAmount()).isEqualByComparingTo("10.00");
    }

    /** "ignores points … below the minimum points" (from 500). */
    @Test
    void pointsFrom500() {
        assertThat(RewardsCalculator.compute(balances(499, "0"), true, false, new BigDecimal("100"), new BigDecimal("100")).pointsAmount())
                .isEqualByComparingTo("0");
        assertThat(RewardsCalculator.compute(balances(500, "0"), true, false, new BigDecimal("100"), new BigDecimal("100")).pointsAmount())
                .isEqualByComparingTo("5.00");
        Balances noMinimum = new Balances(BigDecimal.ZERO, 499, new BigDecimal("0.01"), null, null);
        assertThat(RewardsCalculator.usablePoints(noMinimum)).isZero();   // default minimum 500
    }

    /** "redeems whole ringgit of points": pointsRedeemable(1250, 100) = 12, (1250, 10) = 5. */
    @Test
    void redeemable() {
        assertThat(RewardsCalculator.redeemable(balances(1250, "0"), new BigDecimal("100"))).isEqualByComparingTo("12");
        assertThat(RewardsCalculator.redeemable(balances(1250, "0"), new BigDecimal("10"))).isEqualByComparingTo("5");
        assertThat(RewardsCalculator.usableWholeRinggit(balances(1250, "0"))).isEqualTo(1200);
    }

    @Test
    void mergeCapsNewLinesToo() {
        CartData guest = new CartData("g-1", CartMeta.EMPTY, List.of(line("a", "b", null, null, 14)), true);
        assertThat(CartMerger.merge(guest, CartData.empty("c-3"), 3L, 10).lines()).extracting(CartLine::qty).containsExactly(10);
    }
}
