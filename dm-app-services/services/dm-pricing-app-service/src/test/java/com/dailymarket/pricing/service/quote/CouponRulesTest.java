package com.dailymarket.pricing.service.quote;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class CouponRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 28);

    private static CouponRules.Facts coupon(String code, String min, int perCustomer, Integer total, LocalDate starts,
                                            LocalDate expires, boolean firstOrder) {
        return new CouponRules.Facts(code, true, starts, expires, new BigDecimal(min), perCustomer, total, firstOrder);
    }

    private static final CouponRules.Facts FRESH5 = coupon("FRESH5", "40.00", 3, null, null, LocalDate.of(2026, 12, 15), false);

    @Test
    void validCoupon() {
        var c = CouponRules.check("fresh5", FRESH5, new CouponRules.Usage(1, 10), 2L, new BigDecimal("64.00"), TODAY);
        assertThat(c.valid()).isTrue();
        assertThat(c.message()).isEqualTo("FRESH5 applied. Use 2 of 3.");
    }

    @Test
    void unknownIsNotFoundAndSwitchedOffIsInactive() {
        assertThat(CouponRules.check("NOPE", null, null, 1L, BigDecimal.TEN, TODAY).reason()).isEqualTo("PROMO_NOT_FOUND");
        var inactive = new CouponRules.Facts("OLD", false, null, LocalDate.of(2027, 1, 1), BigDecimal.ZERO, 1, null, false);
        var c = CouponRules.check("OLD", inactive, null, 1L, BigDecimal.TEN, TODAY);
        assertThat(c.reason()).isEqualTo("PROMO_INACTIVE");
        assertThat(c.message()).isEqualTo("OLD is not available right now.");
    }

    /** pricing-rules.test.ts "applies maxUses as the total limit and perCustomer per shopper". */
    @Test
    void totalLimitAndPerCustomerLimit() {
        LocalDate dec31 = LocalDate.of(2026, 12, 31);
        assertThat(CouponRules.check("SAVE10", coupon("SAVE10", "0", 1, 100, null, dec31, false),
                new CouponRules.Usage(1, 10), 1L, BigDecimal.TEN, TODAY).reason()).isEqualTo("PROMO_USED_UP");
        var full = CouponRules.check("SAVE10", coupon("SAVE10", "0", 3, 10, null, dec31, false),
                new CouponRules.Usage(0, 10), 1L, BigDecimal.TEN, TODAY);
        assertThat(full.reason()).isEqualTo("PROMO_USED_UP");
        assertThat(full.message()).isEqualTo("SAVE10 has been fully redeemed — no uses left.");
        assertThat(CouponRules.check("SAVE10", coupon("SAVE10", "0", 3, 100, null, dec31, false),
                new CouponRules.Usage(2, 50), 1L, BigDecimal.TEN, TODAY).valid()).isTrue();
    }

    @Test
    void expiryDayIsInclusive() {
        var lastDay = coupon("LAST", "0", 1, null, null, TODAY, false);
        assertThat(CouponRules.check("LAST", lastDay, null, 1L, BigDecimal.TEN, TODAY).valid()).isTrue();
        var expired = CouponRules.check("LAST", lastDay, null, 1L, BigDecimal.TEN, TODAY.plusDays(1));
        assertThat(expired.reason()).isEqualTo("PROMO_EXPIRED");
        assertThat(expired.message()).isEqualTo("LAST expired on 2026-11-28.");
    }

    @Test
    void notStartedYet() {
        var future = coupon("SOON", "0", 1, null, TODAY.plusDays(2), TODAY.plusDays(10), false);
        assertThat(CouponRules.check("SOON", future, null, 1L, BigDecimal.TEN, TODAY).reason()).isEqualTo("PROMO_NOT_STARTED");
    }

    @Test
    void perCustomerLimit() {
        var welcome = coupon("WELCOME20", "100", 1, null, null, LocalDate.of(2026, 12, 31), true);
        var c = CouponRules.check("WELCOME20", welcome, new CouponRules.Usage(1, 1), 1L, new BigDecimal("150"), TODAY);
        assertThat(c.reason()).isEqualTo("PROMO_USED_UP");
        assertThat(c.message()).isEqualTo("You have used WELCOME20 1/1 times — no uses left.");
    }

    @Test
    void totalLimitAppliesToGuestsToo() {
        var limited = coupon("FLASH", "0", 5, 100, null, LocalDate.of(2026, 12, 31), false);
        assertThat(CouponRules.check("FLASH", limited, new CouponRules.Usage(0, 100), null, BigDecimal.TEN, TODAY).reason())
                .isEqualTo("PROMO_USED_UP");
    }

    @Test
    void guestsSkipThePerCustomerLimitButFirstOrderCodesNeedLogin() {
        assertThat(CouponRules.check("FRESH5", FRESH5, new CouponRules.Usage(9, 9), null, new BigDecimal("50"), TODAY).valid()).isTrue();
        var welcome = coupon("WELCOME20", "100", 1, null, null, LocalDate.of(2026, 12, 31), true);
        assertThat(CouponRules.check("WELCOME20", welcome, null, null, new BigDecimal("150"), TODAY).reason()).isEqualTo("LOGIN_REQUIRED");
    }

    @Test
    void minimumSpendSaysHowMuchMore() {
        var c = CouponRules.check("FRESH5", FRESH5, CouponRules.Usage.NONE, 1L, new BigDecimal("28.00"), TODAY);
        assertThat(c.valid()).isFalse();
        assertThat(c.reason()).isEqualTo("PROMO_MIN_SPEND");
        assertThat(c.message()).isEqualTo("Add RM12.00 more to use FRESH5.");
    }

    @Test
    void remainingUses() {
        assertThat(CouponRules.remaining(FRESH5, new CouponRules.Usage(1, 4))).isEqualTo(2);
        assertThat(CouponRules.remaining(FRESH5, new CouponRules.Usage(5, 5))).isZero();
    }
}
