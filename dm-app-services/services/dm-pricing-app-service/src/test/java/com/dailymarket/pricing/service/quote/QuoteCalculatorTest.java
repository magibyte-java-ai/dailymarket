package com.dailymarket.pricing.service.quote;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.pricing.domain.DiscountType;
import com.dailymarket.pricing.domain.PromotionType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Same cases and numbers as the storefront contract, dm-app-web/src/mocks/handlers/pricing-rules.test.ts (computeTotals,
 * shippingFee, couponDiscount, promotionSavings). Points and wallet amounts are worked out by dm-cart-app-service and passed in.
 * Categories: fish = 1, shellfish = 2, chicken = 3 (exempt), ready = 4 (sst), frozen/dry (sst, no id).
 */
class QuoteCalculatorTest {

    private final QuoteCalculator calc = new QuoteCalculator();
    private static final Map<String, BigDecimal> RATES = Map.of("exempt", BigDecimal.ZERO, "sst", new BigDecimal("5.00"));

    private static final long GROUPER = 1, PRAWN = 2, RENDANG = 4, WINGS = 5;
    private static final long FISH = 1, SHELLFISH = 2, CHICKEN = 3, READY = 4;

    private static BigDecimal m(String v) {
        return new BigDecimal(v);
    }

    private static QuoteCalculator.Line line(long productId, Long categoryId, String taxClass, int qty, String unit) {
        return new QuoteCalculator.Line(productId, categoryId, taxClass, qty, m(unit).multiply(BigDecimal.valueOf(qty)));
    }

    private static QuoteCalculator.Line fish(int qty, String unit) {
        return line(GROUPER, FISH, "exempt", qty, unit);
    }

    private static QuoteCalculator.Line fish(int qty) {
        return fish(qty, "20");
    }

    private static QuoteCalculator.Line ready(int qty, String unit) {
        return line(RENDANG, READY, "sst", qty, unit);
    }

    /** zone A standard delivery: RM8, free over RM120 */
    private static final String ZONE_A_FEE = "8", ZONE_A_FREE = "120";

    private static QuoteCalculator.Input in(List<QuoteCalculator.Line> lines, List<QuoteCalculator.Promo> promos,
                                            QuoteCalculator.Coupon coupon, String fee, String freeOver) {
        return new QuoteCalculator.Input(lines, promos, coupon, RATES, fee == null ? null : m(fee), 0, null, null,
                freeOver == null ? null : m(freeOver));
    }

    private static QuoteCalculator.Promo percent(String id, Long categoryId, Set<Long> products, String pct) {
        return new QuoteCalculator.Promo(id, id, PromotionType.PERCENT, m(pct), null, BigDecimal.ZERO, null, null, categoryId, products, 100);
    }

    private static QuoteCalculator.Promo bxgy(String id, Long categoryId, Set<Long> products, int buy, int get) {
        return new QuoteCalculator.Promo(id, id, PromotionType.BXGY, null, null, BigDecimal.ZERO, buy, get, categoryId, products, 100);
    }

    private static QuoteCalculator.Promo threshold(String id, String off, String min) {
        return new QuoteCalculator.Promo(id, id, PromotionType.THRESHOLD, null, m(off), m(min), null, null, null, Set.of(), 100);
    }

    private static QuoteCalculator.Coupon coupon(DiscountType type, String value) {
        return new QuoteCalculator.Coupon("C", type, m(value), null);
    }

    // ---------------------------------------------------------------- computeTotals

    @Test
    void followsTheTotalsFormula() {
        var r = calc.calculate(new QuoteCalculator.Input(
                List.of(fish(2), ready(2, "10"), line(PRAWN, SHELLFISH, "exempt", 1, "30")),
                List.of(percent("flash", SHELLFISH, Set.of(), "15")), coupon(DiscountType.PERCENT, "10"), RATES,
                m(ZONE_A_FEE), 1000, m("10"), m("5"), m(ZONE_A_FREE)));
        assertThat(r.subtotal()).isEqualByComparingTo("90");
        assertThat(r.discount()).isEqualByComparingTo("9");
        assertThat(r.promoTotal()).isEqualByComparingTo("4.5");
        assertThat(r.shipping()).isEqualByComparingTo("8");       // net 81 < RM120
        assertThat(r.sst()).isEqualByComparingTo("1");            // 5% of RM20 ready food
        assertThat(r.pointsUsed()).isEqualTo(1000);
        BigDecimal formula = r.subtotal().subtract(r.discount()).subtract(r.promoTotal()).add(r.shipping()).add(r.sst())
                .subtract(r.pointsAmount()).subtract(r.walletAmount());
        assertThat(r.total()).isEqualByComparingTo(formula).isEqualByComparingTo("70.5");
    }

    @Test
    void shippingIsNullWhenNoMethodIsChosen() {
        var r = calc.calculate(in(List.of(fish(2)), List.of(), null, null, null));
        assertThat(r.shipping()).isNull();
        assertThat(r.total()).isEqualByComparingTo("40");
    }

    @Test
    void freeStandardDeliveryOverTheThresholdWithoutAStruckThroughFee() {
        var r = calc.calculate(in(List.of(fish(6)), List.of(), null, ZONE_A_FEE, ZONE_A_FREE));
        assertThat(r.shipping()).isEqualByComparingTo("0");
        assertThat(r.shippingSaved()).isEqualByComparingTo("0");
    }

    @Test
    void theCouponDiscountNotPromotionsCountsTowardsFreeDelivery() {
        // 130 − 13 (10%) = 117 < 120 → fee applies
        var r = calc.calculate(in(List.of(fish(1, "130")), List.of(), coupon(DiscountType.PERCENT, "10"), ZONE_A_FEE, ZONE_A_FREE));
        assertThat(r.shipping()).isEqualByComparingTo("8");
        // promotions don't lower the net for delivery: 130 with a 15% promo is still free
        var promo = calc.calculate(in(List.of(fish(1, "130")), List.of(percent("p", FISH, Set.of(), "15")), null, ZONE_A_FEE, ZONE_A_FREE));
        assertThat(promo.shipping()).isEqualByComparingTo("0");
    }

    @Test
    void expressIsNeverFreeByAmount() {
        // express in zone A: RM18, no free-delivery threshold
        var r = calc.calculate(in(List.of(fish(10)), List.of(), null, "18", null));
        assertThat(r.shipping()).isEqualByComparingTo("18");
    }

    @Test
    void freeShippingCouponMakesDeliveryFreeAndShowsTheSavedFee() {
        var freeDel = new QuoteCalculator.Coupon("FREEDEL5", DiscountType.FREESHIP, BigDecimal.ZERO, null);
        var r = calc.calculate(in(List.of(fish(3)), List.of(), freeDel, ZONE_A_FEE, ZONE_A_FREE));
        assertThat(r.shipping()).isEqualByComparingTo("0");
        assertThat(r.shippingSaved()).isEqualByComparingTo("8");
        assertThat(r.discount()).isEqualByComparingTo("0");
        assertThat(r.couponApplied()).isTrue();
        assertThat(r.total()).isEqualByComparingTo("60");
    }

    @Test
    void sstOnlyOnTaxableCategoriesOnTheLineTotals() {
        assertThat(calc.calculate(in(List.of(fish(5)), List.of(), null, null, null)).sst()).isEqualByComparingTo("0");
        assertThat(calc.calculate(in(List.of(ready(3, "12.5")), List.of(), null, null, null)).sst()).isEqualByComparingTo("1.88");
        var frozenAndDry = calc.calculate(in(List.of(line(10, null, "sst", 1, "20"), line(11, null, "sst", 1, "10")),
                List.of(), null, null, null));
        assertThat(frozenAndDry.sst()).isEqualByComparingTo("1.5");
        assertThat(frozenAndDry.taxRate()).isEqualByComparingTo("0.05");
    }

    @Test
    void pointsAndWalletNeverTakeTheTotalBelowZero() {
        var r = calc.calculate(new QuoteCalculator.Input(List.of(fish(1)), List.of(), null, RATES, null, 1000, m("10"), m("10"), null));
        assertThat(r.total()).isEqualByComparingTo("0");
    }

    @Test
    void emptySelectionIsAllZeroIncludingDelivery() {
        var r = calc.calculate(in(List.of(), List.of(), null, ZONE_A_FEE, ZONE_A_FREE));
        assertThat(r.subtotal()).isEqualByComparingTo("0");
        assertThat(r.shipping()).isEqualByComparingTo("0");
        assertThat(r.total()).isEqualByComparingTo("0");
    }

    @Test
    void pickupIsFree() {
        assertThat(calc.calculate(in(List.of(fish(1)), List.of(), null, "0", null)).shipping()).isEqualByComparingTo("0");
    }

    // ---------------------------------------------------------------- shippingFee

    @Test
    void zoneFeeAndThresholds() {
        // zone D standard: RM18, free over RM250; no zone: method default RM12, free over RM168
        assertThat(calc.calculate(in(List.of(fish(1, "50")), List.of(), null, "18", "250")).shipping()).isEqualByComparingTo("18");
        assertThat(calc.calculate(in(List.of(fish(1, "250")), List.of(), null, "18", "250")).shipping()).isEqualByComparingTo("0");
        assertThat(calc.calculate(in(List.of(fish(1, "50")), List.of(), null, "12", "168")).shipping()).isEqualByComparingTo("12");
        assertThat(calc.calculate(in(List.of(fish(1, "168")), List.of(), null, "12", "168")).shipping()).isEqualByComparingTo("0");
    }

    // ---------------------------------------------------------------- couponDiscount

    @Test
    void percentAndFixedCoupons() {
        assertThat(calc.calculate(in(List.of(fish(1, "100")), List.of(), coupon(DiscountType.PERCENT, "15"), null, null)).discount())
                .isEqualByComparingTo("15");
        // fixed RM20 on a RM12 basket: capped at the subtotal
        var fixed = calc.calculate(in(List.of(fish(1, "12")), List.of(), coupon(DiscountType.FIXED, "20"), null, null));
        assertThat(fixed.discount()).isEqualByComparingTo("12");
        assertThat(fixed.total()).isEqualByComparingTo("0");
    }

    @Test
    void percentCouponIsOnTheSubtotalNotAfterPromotions_andRespectsAMaxDiscount() {
        var promo = percent("flash", SHELLFISH, Set.of(), "15");
        var r = calc.calculate(in(List.of(line(PRAWN, SHELLFISH, "exempt", 4, "32")), List.of(promo),
                coupon(DiscountType.PERCENT, "15"), null, null));
        assertThat(r.promoTotal()).isEqualByComparingTo("19.20");
        assertThat(r.discount()).isEqualByComparingTo("19.20");
        var capped = calc.calculate(in(List.of(line(PRAWN, SHELLFISH, "exempt", 4, "32")), List.of(),
                new QuoteCalculator.Coupon("SEAFOOD15", DiscountType.PERCENT, m("15"), m("10")), null, null));
        assertThat(capped.discount()).isEqualByComparingTo("10");
    }

    // ---------------------------------------------------------------- promotionSavings

    private static final List<QuoteCalculator.Line> WINGS_AND_FISH =
            List.of(line(WINGS, CHICKEN, "exempt", 5, "8"), fish(1));

    @Test
    void buyOneFreeOnePerPair() {
        var r = calc.calculate(in(WINGS_AND_FISH, List.of(bxgy("b", CHICKEN, Set.of(), 1, 1)), null, null, null));
        assertThat(r.promotions()).containsExactly(new QuoteCalculator.AppliedPromotion("b", "b", m("16.00")));
    }

    @Test
    void buyNGetMAndThreshold() {
        assertThat(calc.calculate(in(WINGS_AND_FISH, List.of(bxgy("x", null, Set.of(WINGS), 2, 1)), null, null, null)).promoTotal())
                .isEqualByComparingTo("8");
        // subtotal 60 ≥ 50 → RM5 off
        assertThat(calc.calculate(in(WINGS_AND_FISH, List.of(threshold("t", "5", "50")), null, null, null)).promoTotal())
                .isEqualByComparingTo("5");
        // subtotal 40 < 50 → nothing
        var under = calc.calculate(in(List.of(line(WINGS, CHICKEN, "exempt", 5, "8")), List.of(threshold("t", "5", "50")), null, null, null));
        assertThat(under.promotions()).isEmpty();
    }

    @Test
    void promotionsMatchListedProductsOrTheCategoryAndStack() {
        var byProduct = percent("p", null, Set.of(GROUPER), "10");
        var byCategory = percent("c", FISH, Set.of(), "10");
        var r = calc.calculate(in(List.of(fish(1, "100")), List.of(byProduct, byCategory), null, null, null));
        assertThat(r.promoTotal()).isEqualByComparingTo("20");      // both apply, like the prototype
        var none = calc.calculate(in(List.of(fish(1, "100")), List.of(percent("x", SHELLFISH, Set.of(), "15")), null, null, null));
        assertThat(none.promotions()).isEmpty();
    }

    @Test
    void seedPromotions() {
        // flash-shellfish: 15% off shellfish; bogo-kembung: buy 2 get 1 (kembung = product 7)
        var flash = percent("flash-shellfish", SHELLFISH, Set.of(), "15");
        var bogo = bxgy("bogo-kembung", null, Set.of(7L), 2, 1);
        var r = calc.calculate(in(List.of(line(PRAWN, SHELLFISH, "exempt", 2, "32"), line(7, FISH, "exempt", 3, "9.90")),
                List.of(flash, bogo), null, null, null));
        assertThat(r.promotions()).extracting(QuoteCalculator.AppliedPromotion::amount)
                .usingElementComparator(BigDecimal::compareTo).containsExactly(m("9.60"), m("9.90"));
        assertThat(r.total()).isEqualByComparingTo("74.20");
    }
}
