package com.dailymarket.pricing.service;

import java.util.Locale;
import org.springframework.context.i18n.LocaleContextHolder;

/** The caller's language from Accept-Language: en (default), zh or ms. */
public final class Lang {

    private Lang() {}

    public static String current() {
        return normalize(LocaleContextHolder.getLocale());
    }

    static String normalize(Locale locale) {
        if (locale == null) return "en";
        String l = locale.getLanguage();
        return "zh".equals(l) || "ms".equals(l) ? l : "en";
    }
}
