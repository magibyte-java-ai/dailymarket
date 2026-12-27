package com.dailymarket.delivery.dto;

import java.time.LocalDate;
import java.util.List;

/** delivery.calendar: one month of days with their state, plus the bookable range and the zone's rules. */
public record CalendarResponse(String month, ZoneRef zone, LocalDate firstBookable, LocalDate lastBookable,
                               String firstMonth, String lastMonth, List<Day> days, List<Integer> zoneDays,
                               Integer leadDays, Integer orderCutoffHour) {

    /** state: available, full, holiday, closed, past, beyond. */
    public record Day(LocalDate date, String state, String reason) {}
}