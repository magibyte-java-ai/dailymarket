package com.dailymarket.catalog.config;

import java.util.Locale;
import java.util.Set;

/** Resolves the response language from {@code Accept-Language}: en, zh or ms; anything else falls back to en. */
public final class Lang {

    public static final String DEFAULT = "en";
    public static final Set<String> SUPPORTED = Set.of("en", "zh", "ms");

    private Lang() {}

    /** "zh-CN,zh;q=0.9,en;q=0.8" → "zh"; the first supported language in the header wins. */
    public static String resolve(String acceptLanguage) {
        if (acceptLanguage == null || acceptLanguage.isBlank()) return DEFAULT;
        for (String part : acceptLanguage.split(",")) {
            String tag = part.split(";")[0].trim().toLowerCase(Locale.ROOT);
            if (tag.isEmpty()) continue;
            String primary = tag.split("[-_]")[0];
            if (SUPPORTED.contains(primary)) return primary;
        }
        return DEFAULT;
    }

    /** The translated value when present, otherwise the English base value. */
    public static String pick(String translated, String english) {
        return translated == null || translated.isBlank() ? english : translated;
    }
}
