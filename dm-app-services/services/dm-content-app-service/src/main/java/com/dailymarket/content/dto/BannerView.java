package com.dailymarket.content.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;
import lombok.Builder;

/**
 * Banner (frontend api/types Banner). {@code startsAt} / {@code endsAt} are ISO timestamps in Malaysia time
 * (+08:00) so the admin's {@code slice(0, 10)} gives the calendar day; "" when unlimited, like the prototype.
 * {@code live} and {@code i18n} are admin-only.
 */
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BannerView(String id, String title, String text, String cta, String href, String theme, String image,
                         boolean active, String startsAt, String endsAt, int sort, Boolean live,
                         Map<String, BannerInput.Translation> i18n) {}
