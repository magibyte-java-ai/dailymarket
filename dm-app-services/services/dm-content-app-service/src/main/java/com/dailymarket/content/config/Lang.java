package com.dailymarket.content.config;

import java.util.Locale;
import java.util.Set;

/** Response language from Accept-Language: en, zh or ms (default en). */
public final class Lang {
    public static final String DEFAULT = "en";
    public static final Set<String> SUPPORTED = Set.of("en", "zh", "ms");

    private Lang() {}

    public static String resolve(String acceptLanguage) {
        if (acceptLanguage == null || acceptLanguage.isBlank()) return DEFAULT;
        for (String part : acceptLanguage.split(",")) {
            String primary = part.split(";")[0].trim().toLowerCase(Locale.ROOT).split("[-_]")[0];
            if (SUPPORTED.contains(primary)) return primary;
        }
        return DEFAULT;
    }

    public static String pick(String translated, String english) {
        return translated == null || translated.isBlank() ? english : translated;
    }
}