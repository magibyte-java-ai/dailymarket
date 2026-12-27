package com.dailymarket.catalog.service;

import com.dailymarket.platform.error.ApiException;
import java.text.Normalizer;
import java.util.Locale;

/** URL-safe ids from labels: "Prawns & shrimp" → "prawns-shrimp". */
public final class Slugs {

    private Slugs() {}

    public static String of(String label, String field) {
        String s = label == null ? "" : Normalizer.normalize(label, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-+|-+$)", "");
        if (s.isEmpty()) throw ApiException.validation(field, "Use at least one letter or digit.");
        return s.length() > 80 ? s.substring(0, 80).replaceAll("-+$", "") : s;
    }
}
