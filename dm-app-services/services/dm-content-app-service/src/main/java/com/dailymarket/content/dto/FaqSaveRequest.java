package com.dailymarket.content.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * admin.faq.save: the whole FAQ in display order (prototype saveFaq). Rows without a question are dropped and an
 * answer may be empty. Items are matched to existing rows by their English question (so translations survive
 * edits of the answer); rows left out are removed.
 */
public record FaqSaveRequest(@NotNull(message = "Send the FAQ items.") @Size(max = 200) List<@Valid Item> items) {

    public record Item(@Size(max = 300, message = "Up to 300 characters.") String q,
                       @Size(max = 4000, message = "Up to 4000 characters.") String a,
                       Boolean active,
                       Map<String, @Valid Translation> i18n) {}

    public record Translation(@Size(max = 300) String q, @Size(max = 4000) String a) {}
}
