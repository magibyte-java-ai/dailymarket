package com.dailymarket.delivery.service;

import com.dailymarket.delivery.domain.DeliveryMethod;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure date rules (same as prototype/js/delivery.js): notice days + order cut-off, booking window, holidays and
 * closures, the zone's delivery weekdays, and the same-day express cut-off. Capacity ("full") is added by the caller.
 */
public final class DeliveryCalendar {

    public static final String AVAILABLE = "available";
    public static final String FULL = "full";
    public static final String HOLIDAY = "holiday";
    public static final String CLOSED = "closed";
    public static final String PAST = "past";
    public static final String BEYOND = "beyond";

    public record DayState(String state, String reason) {
        public boolean available() {
            return AVAILABLE.equals(state);
        }
    }

    private final ZonedDateTime now;
    private final int windowDays;
    private final int orderCutoffHour;
    private final int expressCutoffHour;
    private final Map<LocalDate, String> blackouts;

    public DeliveryCalendar(ZonedDateTime now, int windowDays, int orderCutoffHour, int expressCutoffHour,
                            Map<LocalDate, String> blackouts) {
        this.now = now;
        this.windowDays = windowDays;
        this.orderCutoffHour = orderCutoffHour;
        this.expressCutoffHour = expressCutoffHour;
        this.blackouts = blackouts == null ? Map.of() : blackouts;
    }

    public ZonedDateTime now() {
        return now;
    }

    public LocalDate today() {
        return now.toLocalDate();
    }

    public LocalDate lastBookable() {
        return today().plusDays(windowDays);
    }

    /** Earliest date for a method: express today; pickup today (tomorrow after the cut-off); others lead days (+1 after the cut-off). */
    public LocalDate earliest(String methodCode, int leadDays) {
        boolean afterCutoff = now.getHour() >= orderCutoffHour;
        if (DeliveryMethod.EXPRESS.equals(methodCode)) return today();
        if (DeliveryMethod.PICKUP.equals(methodCode)) return today().plusDays(afterCutoff ? 1 : 0);
        return today().plusDays(leadDays + (afterCutoff ? 1 : 0));
    }

    /**
     * @param zoneDays weekdays the zone is served (0 = Sunday); ignored for pickup
     */
    public DayState dayState(LocalDate date, String methodCode, int leadDays, Set<Integer> zoneDays, String zoneName) {
        if (date.isBefore(today())) return new DayState(PAST, "Past date");
        boolean express = DeliveryMethod.EXPRESS.equals(methodCode);
        if (express) {
            if (date.isAfter(today())) return new DayState(BEYOND, "Express delivery is same-day only");
            return express(zoneDays);
        } else if (date.isBefore(earliest(methodCode, leadDays))) {
            return new DayState(PAST, DeliveryMethod.PICKUP.equals(methodCode)
                    ? "Order before " + hour(orderCutoffHour) + " for same-day pickup"
                    : "Needs " + leadDays + " day" + (leadDays > 1 ? "s" : "") + " notice (order before " + hour(orderCutoffHour) + ")");
        }
        if (date.isAfter(lastBookable())) return new DayState(BEYOND, "Bookable up to " + windowDays + " days ahead");
        String blackout = blackouts.get(date);
        if (blackout != null) return new DayState(HOLIDAY, blackout);
        if (!DeliveryMethod.PICKUP.equals(methodCode) && zoneDays != null && !zoneDays.contains(weekday(date))) {
            return new DayState(CLOSED, "No " + (zoneName == null ? "" : zoneName + " ") + "deliveries on "
                    + date.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        }
        return new DayState(AVAILABLE, "Available");
    }

    /**
     * Same-day express today (prototype expressStatus): no express on a holiday or closure, on a weekday the zone
     * isn't served, or after the express cut-off.
     */
    public DayState express(Set<Integer> zoneDays) {
        if (blackouts.containsKey(today())) return new DayState(HOLIDAY, "No express today (holiday)");
        if (zoneDays != null && !zoneDays.contains(weekday(today()))) return new DayState(CLOSED, "No express in your area today");
        if (now.getHour() >= expressCutoffHour) {
            return new DayState(PAST, "Today's express cutoff (" + hour(expressCutoffHour) + ") has passed");
        }
        return new DayState(AVAILABLE, "Arrives today, within 4 hours");
    }

    /** Pickup dates (prototype pickupBlock()): simply the next {@code n} days, starting tomorrow. */
    public List<LocalDate> pickupDates(int n) {
        List<LocalDate> out = new ArrayList<>(n);
        for (int i = 1; i <= n; i++) out.add(today().plusDays(i));
        return out;
    }

    public int windowDays() {
        return windowDays;
    }

    public int orderCutoffHour() {
        return orderCutoffHour;
    }

    /** 0 = Sunday … 6 = Saturday, like delivery_zone_days.weekday. */
    public static int weekday(LocalDate date) {
        return date.getDayOfWeek().getValue() % 7;
    }

    static String hour(int h) {
        int twelve = h % 12 == 0 ? 12 : h % 12;
        return twelve + (h < 12 ? " am" : " pm");
    }
}