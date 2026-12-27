package com.dailymarket.pricing.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.pricing.domain.Coupon;
import com.dailymarket.pricing.domain.DiscountType;
import com.dailymarket.pricing.domain.Promotion;
import com.dailymarket.pricing.domain.PromotionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Promotion LIVE/SCHEDULED/ENDED/OFF, coupon states and API type mapping (admin-marketing.ts, promotions.ts). */
class MarketingStatesTest {

    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-11-28T10:00:00+08:00");
    private static final ZoneId MYT = ZoneId.of("Asia/Kuala_Lumpur");

    private static Promotion promo(String start, String end, boolean active) {
        Promotion p = new Promotion();
        p.setType(PromotionType.PERCENT);
        p.setActive(active);
        Map<String, String> errors = new HashMap<>();
        p.setStartsAt(PromotionService.parseInstant(start, false, MYT, "startsAt", "x", errors));
        p.setEndsAt(PromotionService.parseInstant(end, true, MYT, "endsAt", "x", errors));
        assertThat(errors).isEmpty();
        return p;
    }

    @Test
    void promotionStatesWithOpenEndedDates() {
        assertThat(PromotionService.state(promo("", "", true), NOW)).isEqualTo("live");
        assertThat(PromotionService.state(promo(null, "2026-11-28", true), NOW)).isEqualTo("live");   // end day inclusive
        assertThat(PromotionService.state(promo("2026-12-01", "", true), NOW)).isEqualTo("scheduled");
        assertThat(PromotionService.state(promo("", "2026-11-27", true), NOW)).isEqualTo("ended");
        assertThat(PromotionService.state(promo("", "", false), NOW)).isEqualTo("off");
    }

    @Test
    void badDatesAreReportedPerField() {
        Map<String, String> errors = new HashMap<>();
        PromotionService.parseInstant("next week", false, MYT, "startsAt", "Choose a start date.", errors);
        assertThat(errors).containsEntry("startsAt", "Choose a start date.");
    }

    @Test
    void defaultBadges() {
        assertThat(PromotionService.defaultBadge(PromotionType.PERCENT, new BigDecimal("15.00"), 1, 1)).isEqualTo("-15%");
        assertThat(PromotionService.defaultBadge(PromotionType.BXGY, BigDecimal.ZERO, 2, 1)).isEqualTo("B2F1");
        assertThat(PromotionService.defaultBadge(PromotionType.THRESHOLD, BigDecimal.TEN, 1, 1)).isNull();
    }

    private static Coupon coupon(boolean active, LocalDate starts, LocalDate expires, int perCustomer, Integer total) {
        Coupon c = new Coupon();
        c.setCode("SAVE10");
        c.setActive(active);
        c.setStartsOn(starts);
        c.setExpiresOn(expires);
        c.setMaxUsesPerCustomer(perCustomer);
        c.setMaxUsesTotal(total);
        return c;
    }

    @Test
    void couponStates() {
        LocalDate today = LocalDate.of(2026, 11, 28);
        LocalDate dec31 = LocalDate.of(2026, 12, 31);
        assertThat(CouponService.adminState(coupon(false, null, dec31, 5, null), 0, today)).isEqualTo("off");
        assertThat(CouponService.adminState(coupon(true, null, today.minusDays(1), 5, null), 0, today)).isEqualTo("expired");
        assertThat(CouponService.adminState(coupon(true, today.plusDays(3), dec31, 5, null), 0, today)).isEqualTo("upcoming");
        assertThat(CouponService.adminState(coupon(true, null, dec31, 5, 10), 10, today)).isEqualTo("used-up");
        assertThat(CouponService.adminState(coupon(true, null, today, 5, null), 999, today)).isEqualTo("active");

        assertThat(CouponService.shopperState(coupon(true, null, dec31, 5, null), 3, today)).isEqualTo("active");
        assertThat(CouponService.shopperState(coupon(true, null, dec31, 5, null), 5, today)).isEqualTo("used");
        assertThat(CouponService.shopperState(coupon(true, today.plusDays(1), dec31, 5, null), 0, today)).isEqualTo("upcoming");
        assertThat(CouponService.shopperState(coupon(true, null, today.minusDays(1), 5, null), 0, today)).isEqualTo("expired");
    }

    @Test
    void shippingIsTheApiNameOfFreeship() {
        assertThat(CouponService.apiType(DiscountType.FREESHIP)).isEqualTo("shipping");
        assertThat(CouponService.dbType("shipping")).isEqualTo(DiscountType.FREESHIP);
        assertThat(CouponService.dbType("freeship")).isEqualTo(DiscountType.FREESHIP);
        assertThat(CouponService.dbType("bogus")).isNull();
        assertThat(CouponService.parseDate("2026-12-31T23:59:59+08:00")).isEqualTo(LocalDate.of(2026, 12, 31));
    }
}
