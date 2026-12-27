package com.dailymarket.delivery.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.dto.DeliverySettingsDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.HandlingDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.MethodDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.SpecialDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.StoreDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.ZoneDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Rules added to match the storefront: express today, pickup dates, notes, admin settings checks, tracking time. */
class StorefrontRulesTest {

    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");
    private static final Set<Integer> WEEKDAYS = Set.of(1, 2, 3, 4, 5, 6);

    /** Monday 23 Nov 2026. */
    private static DeliveryCalendar at(int hour, Map<LocalDate, String> blackouts) {
        return new DeliveryCalendar(ZonedDateTime.of(2026, 11, 23, hour, 0, 0, 0, KL), 45, 14, 16, blackouts);
    }

    @Test
    void expressFollowsThePrototypeOrder() {
        assertThat(at(10, Map.of()).express(WEEKDAYS))
                .isEqualTo(new DeliveryCalendar.DayState(DeliveryCalendar.AVAILABLE, "Arrives today, within 4 hours"));
        assertThat(at(10, Map.of(LocalDate.of(2026, 11, 23), "Deepavali")).express(WEEKDAYS).reason())
                .isEqualTo("No express today (holiday)");
        assertThat(at(10, Map.of()).express(Set.of(0, 2)).reason()).isEqualTo("No express in your area today");
        assertThat(at(16, Map.of()).express(WEEKDAYS).reason()).isEqualTo("Today's express cutoff (4 pm) has passed");
    }

    @Test
    void pickupDatesAreTheNextSevenDaysFromTomorrow() {
        List<LocalDate> dates = at(15, Map.of(LocalDate.of(2026, 11, 25), "Closed")).pickupDates(7);
        assertThat(dates).hasSize(7).first().isEqualTo(LocalDate.of(2026, 11, 24));
        assertThat(dates).last().isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(dates).contains(LocalDate.of(2026, 11, 25));          // simply the next 7 days
    }

    @Test
    void specialDeliveryUsesTheSameWindowAsEveryMethod() {
        DeliveryCalendar cal = at(10, Map.of());
        assertThat(cal.dayState(LocalDate.of(2027, 1, 7), DeliveryMethod.SPECIAL, 1, WEEKDAYS, "A").available()).isTrue();  // day 45
        assertThat(cal.dayState(LocalDate.of(2027, 1, 8), DeliveryMethod.SPECIAL, 1, WEEKDAYS, "A").state()).isEqualTo(DeliveryCalendar.BEYOND);
    }

    @Test
    void noticeReasonAndNextAvailableAfterTheCutoff() {
        DeliveryCalendar cal = at(15, Map.of());
        assertThat(cal.dayState(LocalDate.of(2026, 11, 24), DeliveryMethod.SCHEDULED, 1, WEEKDAYS, "A").reason())
                .isEqualTo("Needs 1 day notice (order before 2 pm)");
        assertThat(QuoteService.nextAvailable(cal, 1, WEEKDAYS, "A", Set.of())).isEqualTo(LocalDate.of(2026, 11, 25));
        assertThat(QuoteService.nextAvailable(cal, 1, WEEKDAYS, "A", Set.of(LocalDate.of(2026, 11, 25))))
                .isEqualTo(LocalDate.of(2026, 11, 26));                                     // fully booked day skipped
        assertThat(QuoteService.NOTE_DATE.format(LocalDate.of(2026, 12, 22))).isEqualTo("Tue, 22 Dec");
    }

    @Test
    void iconsAndGroups() {
        assertThat(QuoteService.icon("pickup")).isEqualTo("\uD83C\uDFEA");
        DeliveryMethod m = new DeliveryMethod();
        m.setMethodGroup("collect");
        assertThat(QuoteService.group(m)).isEqualTo("pickup");
    }

    @Test
    void trackingTimeFormat() {
        assertThat(TrackingService.when(OffsetDateTime.parse("2026-11-25T01:05:00Z"), KL)).isEqualTo("Wed 25 Nov, 9:05 am");
        assertThat(TrackingService.LONG_DAY.format(LocalDate.of(2026, 12, 22))).isEqualTo("Tuesday, 22 Dec");
    }

    // ---------------------------------------------------------------- admin settings

    private static final Function<String, String> GROUPS = id -> switch (id) {
        case "standard", "express", "scheduled", "special" -> "delivery";
        case "pickup" -> "collect";
        default -> null;
    };

    private static DeliverySettingsDto valid() {
        Map<String, BigDecimal> fees = new HashMap<>();
        fees.put("standard", new BigDecimal("8"));
        fees.put("express", null);
        return new DeliverySettingsDto(
                List.of(new MethodDto("standard", "delivery", null, "Normal Delivery", null, new BigDecimal("12"), new BigDecimal("168"), true),
                        new MethodDto("pickup", "collect", null, "Self Pickup", null, BigDecimal.ZERO, null, true)),
                List.of(new ZoneDto("A", "KL", "KLCC", List.of(List.of(50000, 50999)), List.of(1, 2), fees, new BigDecimal("120"), 1),
                        new ZoneDto("B", "Greater KL", "", List.of(List.of(51000, 54999)), List.of(1), Map.of(), null, 0)),
                45, 14, 16, Map.of("2026-12-25", "Christmas Day"), Map.of("2026-12-08", "Stocktake"),
                List.of("Morning (9 am \u2013 1 pm)"), new SpecialDto(7, List.of("8 am \u2013 10 am"), List.of(new HandlingDto("ice", "Extra ice packs"))),
                List.of(new StoreDto("mont-kiara", "DailyMart Mont Kiara", "50480 KL", null)), List.of("10am \u2013 12pm"), 20);
    }

    @Test
    void validSettingsPass() {
        assertThat(DeliverySettingsRules.validate(valid(), GROUPS)).isEmpty();
    }

    @Test
    void settingsMessagesMatchThePrototype() {
        DeliverySettingsDto v = valid();
        DeliverySettingsDto bad = new DeliverySettingsDto(
                List.of(new MethodDto("standard", "delivery", null, " ", null, new BigDecimal("-1"), null, false), v.shipping().get(1)),
                List.of(v.zones().get(0), new ZoneDto("B", "Greater KL", "", List.of(List.of(50500, 51000)), List.of(), Map.of(), null, 9)),
                5, 24, 16, Map.of("25-12", "x"), Map.of("2026-12-08", " "), List.of("A", "a"),
                new SpecialDto(0, List.of(""), List.of()), List.of(new StoreDto("x", "", "addr", null)), List.of("1pm"), 0);
        Map<String, String> e = DeliverySettingsRules.validate(bad, GROUPS);
        assertThat(e).containsEntry("shipping", "Keep at least one delivery option on.")
                .containsEntry("shipping.0.label", "Every option needs a name.")
                .containsEntry("shipping.0.fee", ": base fee must be 0 or more.")
                .containsEntry("zones.1.days", "Zone B: pick at least one delivery day.")
                .containsEntry("zones.1.leadDays", "Zone B: days' notice must be 0\u20137.")
                .containsEntry("zones", "Zones A and B both cover 50500\u201350999.")
                .containsEntry("windowDays", "Book up to must be 7\u201390 days.")
                .containsEntry("orderCutoffHour", "Choose an hour.")
                .containsEntry("holidays", "\u201c25-12\u201d isn't a date.")
                .containsEntry("closures", "2026-12-08: enter the reason shoppers will see.")
                .containsEntry("scheduledWindows", "Windows must be unique and not empty.")
                .containsEntry("special.slots", "Slots must be unique and not empty.")
                .containsEntry("pickupStores.0", "Store name and address are required.")
                .containsEntry("slotCapacity", "Orders per slot must be 1\u2013500.")
                .containsEntry("special.daysAhead", "Special Delivery days ahead must be 1\u201360.");
        assertThat(DeliverySettingsRules.validate(new DeliverySettingsDto(null, null, null, null, null, null, null, null, null, null, null, null), GROUPS))
                .containsEntry("settings", "Send the full delivery settings.");
    }

    @Test
    void overlapInsideOneZone() {
        ZoneDto z = new ZoneDto("A", "KL", "", List.of(List.of(50000, 50100), List.of(50100, 50200)), List.of(1), Map.of(), null, 1);
        assertThat(DeliverySettingsRules.firstOverlap(List.of(z))).isEqualTo("Zone A lists postcodes 50100 twice.");
        assertThat(DeliverySettingsService.slug("DailyMart Bangsar South!")).isEqualTo("dailymart-bangsar-south");
    }
}
