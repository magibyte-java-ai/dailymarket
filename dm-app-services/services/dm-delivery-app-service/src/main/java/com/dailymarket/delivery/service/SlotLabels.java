package com.dailymarket.delivery.service;

import java.time.LocalTime;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Slot labels ("Morning (9 am – 1 pm)", "10am – 12pm") ⇄ times. */
public final class SlotLabels {

    private static final Pattern RANGE = Pattern.compile(
            "(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)\\s*[\\u2013\\u2014-]\\s*(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)",
            Pattern.CASE_INSENSITIVE);

    private SlotLabels() {}

    public record Times(LocalTime start, LocalTime end) {}

    public static Optional<Times> parse(String label) {
        if (label == null) return Optional.empty();
        Matcher m = RANGE.matcher(label);
        if (!m.find()) return Optional.empty();
        LocalTime start = time(m.group(1), m.group(2), m.group(3));
        LocalTime end = time(m.group(4), m.group(5), m.group(6));
        if (start == null || end == null || !end.isAfter(start)) return Optional.empty();
        return Optional.of(new Times(start, end));
    }

    private static LocalTime time(String h, String min, String ampm) {
        int hour = Integer.parseInt(h);
        if (hour < 1 || hour > 12) return null;
        boolean pm = ampm.toLowerCase(Locale.ROOT).equals("pm");
        hour = hour % 12 + (pm ? 12 : 0);
        return LocalTime.of(hour, min == null ? 0 : Integer.parseInt(min));
    }

    /** "9 am", "1:30 pm". */
    public static String format(LocalTime t) {
        int h = t.getHour() % 12 == 0 ? 12 : t.getHour() % 12;
        return h + (t.getMinute() == 0 ? "" : String.format(":%02d", t.getMinute())) + (t.getHour() < 12 ? " am" : " pm");
    }

    public static String window(LocalTime from, LocalTime to) {
        return format(from) + " \u2013 " + format(to);
    }
}