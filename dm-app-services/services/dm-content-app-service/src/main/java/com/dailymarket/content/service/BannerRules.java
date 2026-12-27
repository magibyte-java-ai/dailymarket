package com.dailymarket.content.service;

import com.dailymarket.content.dto.BannerInput;
import com.dailymarket.platform.error.ApiException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** The admin banner form's checks (frontend admin-marketing validateBanner) and date handling. */
final class BannerRules {

    private BannerRules() {}

    /** Backgrounds the admin offers (prototype bannerThemes); older rows may still use the legacy ones. */
    static final List<String> THEMES = List.of("teal", "orange", "amber", "navy", "light");
    static final List<String> LEGACY_THEMES = List.of("sky", "rose", "emerald", "slate");
    static final ZoneId MYT = ZoneId.of("Asia/Kuala_Lumpur");
    private static final Pattern LINK = Pattern.compile("^(/|https?://).*");

    /** field → message, empty when valid. Bean Validation already covered blank title and lengths. */
    static Map<String, String> validate(BannerInput in, String currentTheme) {
        Map<String, String> e = new LinkedHashMap<>();
        String cta = trim(in.cta());
        String href = trim(in.href());
        if (!cta.isEmpty() && href.isEmpty()) e.put("href", "Add a link for the button.");
        if (!href.isEmpty() && !LINK.matcher(href).matches()) e.put("href", "Use a page link starting with / (or a full https:// address).");
        String theme = trim(in.theme());
        if (!theme.isEmpty() && !THEMES.contains(theme) && !(LEGACY_THEMES.contains(theme) && theme.equals(currentTheme))) {
            e.put("theme", "Choose a background.");
        }
        OffsetDateTime start;
        OffsetDateTime end;
        try {
            start = start(in.startsAt());
        } catch (DateTimeParseException ex) {
            e.put("startsAt", "Pick a valid start date.");
            start = null;
        }
        try {
            end = end(in.endsAt());
        } catch (DateTimeParseException ex) {
            e.put("endsAt", "Pick a valid end date.");
            end = null;
        }
        if (start != null && end != null && end.isBefore(start)) e.put("endsAt", "End date must be after the start date.");
        return e;
    }

    static void check(BannerInput in, String currentTheme) {
        Map<String, String> e = validate(in, currentTheme);
        if (!e.isEmpty()) throw ApiException.validation(e);
    }

    /** "" → null; "2026-12-01" → that day 00:00 MYT; ISO timestamps as given. */
    static OffsetDateTime start(String s) {
        String v = trim(s);
        if (v.isEmpty()) return null;
        if (v.length() == 10) return LocalDate.parse(v).atStartOfDay(MYT).toOffsetDateTime();
        return OffsetDateTime.parse(v);
    }

    /** "" → null; "2026-12-31" → that day 23:59:59 MYT (the end day is included); ISO timestamps as given. */
    static OffsetDateTime end(String s) {
        String v = trim(s);
        if (v.isEmpty()) return null;
        if (v.length() == 10) return LocalDate.parse(v).atTime(LocalTime.of(23, 59, 59)).atZone(MYT).toOffsetDateTime();
        return OffsetDateTime.parse(v);
    }

    /** ISO timestamp in Malaysia time, or "" (prototype: empty = no limit). */
    static String format(OffsetDateTime t) {
        return t == null ? "" : t.atZoneSameInstant(MYT).toOffsetDateTime().toString();
    }

    /** Prototype hash links ("#/shop?cat=fish") → router paths ("/shop?cat=fish"). */
    static String href(String stored) {
        if (stored == null) return "";
        return stored.startsWith("#/") ? stored.substring(1) : stored;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
