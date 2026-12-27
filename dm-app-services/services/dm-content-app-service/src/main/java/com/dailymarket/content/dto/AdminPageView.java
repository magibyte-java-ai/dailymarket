package com.dailymarket.content.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * The page as the admin editor reads it (frontend ContentPage): English title/body, the zh / ms translations,
 * and the previous English versions (newest first, up to 10) for "restore".
 */
public record AdminPageView(String slug, String title, String body, Map<String, PageInput.Translation> i18n,
                            OffsetDateTime updatedAt, List<Version> versions) {

    public record Version(OffsetDateTime at, String by, String title, String body) {}
}
