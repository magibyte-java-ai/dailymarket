package com.dailymarket.content.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/** content.faq item. {@code i18n} ({zh: {q, a}, ms: …}) only with ?all=1 (the admin editor). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FaqView(String q, String a, Map<String, FaqSaveRequest.Translation> i18n) {
    public FaqView(String q, String a) {
        this(q, a, null);
    }
}
