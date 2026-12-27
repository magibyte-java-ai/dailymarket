package com.dailymarket.content.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * admin.content.save body (frontend ContentPage title/body/i18n). Publishes a new English version, and a new
 * zh / ms version for each translation that changed; a translation with an empty title or text is removed (the
 * shop then shows English). {@code language} (optional, legacy) publishes only that language.
 */
public record PageInput(@NotBlank(message = "Title is required.") @Size(max = 200) String title,
                        @NotBlank(message = "Text is required.") @Size(max = 200_000) String body,
                        Map<String, @Valid Translation> i18n,
                        @Pattern(regexp = "en|zh|ms") String language) {

    public PageInput(String title, String body, String language) {
        this(title, body, null, language);
    }

    public record Translation(@Size(max = 200) String title, @Size(max = 200_000) String body) {}
}
