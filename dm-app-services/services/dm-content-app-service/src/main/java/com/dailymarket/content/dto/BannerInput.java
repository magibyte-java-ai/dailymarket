package com.dailymarket.content.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * admin.banners.save body (frontend BannerInput = Banner without id/sort). {@code id} is only used when creating
 * (PUT /admin/banners/new); otherwise the id comes from the title. {@code startsAt} / {@code endsAt} are
 * "YYYY-MM-DD" dates (the admin's date pickers), full ISO timestamps, or "" for no limit. {@code href} is
 * required only with a button ({@code cta}). The theme and link format are checked in BannerService.
 */
public record BannerInput(
        @Pattern(regexp = "^[a-z0-9-]+$", message = "Use lower-case letters, digits and dashes.") @Size(max = 60) String id,
        @NotBlank(message = "Headline is required.") @Size(max = 60, message = "Up to 60 characters.") String title,
        @Size(max = 120, message = "Up to 120 characters.") String text,
        @Size(max = 24, message = "Up to 24 characters.") String cta,
        @Size(max = 500) String href,
        String theme,
        @Size(max = 500) String image,
        Boolean active,
        String startsAt,
        String endsAt,
        @Min(0) Integer sort,
        Map<String, @Valid Translation> i18n) {

    public record Translation(@Size(max = 60) String title, @Size(max = 120) String text, @Size(max = 24) String cta) {}
}
