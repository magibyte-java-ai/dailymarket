package com.dailymarket.delivery.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.delivery.domain.DeliveryMethod;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DeliveryCalendarTest {

    private static final ZoneId KL = ZoneId.of("Asia/Kuala_Lumpur");
    private static final Set<Integer> WEEKDAYS = Set.of(1, 2, 3, 4, 5, 6);          // no Sunday
    private static final Map<LocalDate, String> HOLIDAYS = Map.of(LocalDate.of(2026, 12, 25), "Christmas Day");

    /** Monday 23 Nov 2026 at the given hour. */
    private static DeliveryCalendar at(int hour) {
        return new DeliveryCalendar(ZonedDateTime.of(2026, 11, 23, hour, 0, 0, 0, KL), 45, 14, 16, HOLIDAYS);
    }

    @Test
    void leadDaysAndCutoff() {
        assertThat(at(10).earliest(DeliveryMethod.STANDARD, 1)).isEqualTo(LocalDate.of(2026, 11, 24));
        assertThat(at(15).earliest(DeliveryMethod.STANDARD, 1)).isEqualTo(LocalDate.of(2026, 11, 25));
        assertThat(at(15).earliest(DeliveryMethod.PICKUP, 1)).isEqualTo(LocalDate.of(2026, 11, 24));
        assertThat(at(10).dayState(LocalDate.of(2026, 11, 23), DeliveryMethod.SCHEDULED, 1, WEEKDAYS, "B").state())
                .isEqualTo(DeliveryCalendar.PAST);
    }

    @Test
    void holidaysClosedWeekdaysAndWindow() {
        DeliveryCalendar cal = at(10);
        assertThat(cal.dayState(LocalDate.of(2026, 12, 25), DeliveryMethod.SCHEDULED, 1, WEEKDAYS, "B"))
                .isEqualTo(new DeliveryCalendar.DayState(DeliveryCalendar.HOLIDAY, "Christmas Day"));
        assertThat(cal.dayState(LocalDate.of(2026, 11, 29), DeliveryMethod.SCHEDULED, 1, WEEKDAYS, "B").state())
                .isEqualTo(DeliveryCalendar.CLOSED);                                            // Sunday
        assertThat(cal.dayState(LocalDate.of(2026, 11, 29), DeliveryMethod.PICKUP, 0, null, null).available()).isTrue();
        assertThat(cal.dayState(LocalDate.of(2027, 1, 8), DeliveryMethod.SCHEDULED, 1, WEEKDAYS, "B").state())
                .isEqualTo(DeliveryCalendar.BEYOND);
        assertThat(cal.dayState(LocalDate.of(2026, 11, 24), DeliveryMethod.SCHEDULED, 1, WEEKDAYS, "B").available()).isTrue();
    }

    @Test
    void expressIsSameDayBeforeTheCutoff() {
        LocalDate today = LocalDate.of(2026, 11, 23);
        assertThat(at(15).dayState(today, DeliveryMethod.EXPRESS, 0, WEEKDAYS, "A").available()).isTrue();
        assertThat(at(16).dayState(today, DeliveryMethod.EXPRESS, 0, WEEKDAYS, "A").reason()).contains("4 pm");
        assertThat(at(10).dayState(today.plusDays(1), DeliveryMethod.EXPRESS, 0, WEEKDAYS, "A").state()).isEqualTo(DeliveryCalendar.BEYOND);
    }
}