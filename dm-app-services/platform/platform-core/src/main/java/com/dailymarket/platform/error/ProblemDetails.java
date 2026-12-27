package com.dailymarket.platform.error;

import java.net.URI;
import java.util.Locale;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/**
 * Builds the RFC 7807 bodies. Every problem carries:
 * <ul>
 *   <li>{@code type}: https://api.dailymarket.com.my/problems/&lt;code&gt;</li>
 *   <li>{@code code}: the API error code (VALIDATION_FAILED, BUSINESS_RULE…)</li>
 *   <li>{@code reason}: the specific rule (OUT_OF_STOCK, PROMO_USED_UP…)</li>
 *   <li>{@code fields}: per-field messages for validation errors</li>
 *   <li>{@code traceId}: to find the request in logs and traces</li>
 * </ul>
 */
public final class ProblemDetails {

    public static final String TYPE_BASE = "https://api.dailymarket.com.my/problems/";

    private ProblemDetails() {}

    public static ProblemDetail of(ErrorCode code, String reason, String detail, Map<String, String> fields) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(code.status(), detail);
        decorate(pd, code, reason, fields);
        return pd;
    }

    public static ProblemDetail of(ApiException ex) {
        return of(ex.code(), ex.reason(), ex.getMessage(), ex.fields());
    }

    /** Adds the DM members to a problem detail produced by Spring MVC. */
    public static void decorate(ProblemDetail pd, ErrorCode code, String reason, Map<String, String> fields) {
        pd.setType(URI.create(TYPE_BASE + code.name().toLowerCase(Locale.ROOT).replace('_', '-')));
        if (pd.getTitle() == null || pd.getTitle().equals(org.springframework.http.HttpStatus.valueOf(pd.getStatus()).getReasonPhrase())) {
            pd.setTitle(code.title());
        }
        pd.setProperty("code", code.name());
        pd.setProperty("reason", reason == null ? code.name() : reason);
        if (fields != null && !fields.isEmpty()) {
            pd.setProperty("fields", fields);
        }
        String traceId = MDC.get("traceId");
        if (traceId != null) {
            pd.setProperty("traceId", traceId);
        }
    }

    public static ErrorCode codeFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> ErrorCode.VALIDATION_FAILED;
            case 401 -> ErrorCode.UNAUTHENTICATED;
            case 403 -> ErrorCode.FORBIDDEN;
            case 404, 405 -> ErrorCode.NOT_FOUND;
            case 409 -> ErrorCode.CONFLICT;
            case 410 -> ErrorCode.GONE;
            case 413 -> ErrorCode.PAYLOAD_TOO_LARGE;
            case 422 -> ErrorCode.BUSINESS_RULE;
            case 429 -> ErrorCode.RATE_LIMITED;
            case 502, 503, 504 -> ErrorCode.SERVICE_UNAVAILABLE;
            default -> status.is4xxClientError() ? ErrorCode.VALIDATION_FAILED : ErrorCode.SERVER_ERROR;
        };
    }
}
