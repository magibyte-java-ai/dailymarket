package com.dailymarket.platform.error;

import org.springframework.http.HttpStatus;

/** The API's error codes (prototype/js/api-spec.js) and their HTTP statuses. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Validation failed"),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Login required"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "Not allowed"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "Not found"),
    CONFLICT(HttpStatus.CONFLICT, "Conflict"),
    /** The resource existed but is no longer usable (expired link or token). */
    GONE(HttpStatus.GONE, "Gone"),
    /** An upload is bigger than allowed (photos, CSV). */
    PAYLOAD_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "File too large"),
    /** A business rule refused the request; the specific rule is in {@code reason} (OUT_OF_STOCK, SLOT_FULL…). */
    BUSINESS_RULE(HttpStatus.UNPROCESSABLE_ENTITY, "Business rule"),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests"),
    /** A dependency is down or its circuit breaker is open. */
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Service temporarily unavailable"),
    SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Server error");

    private final HttpStatus status;
    private final String title;

    ErrorCode(HttpStatus status, String title) {
        this.status = status;
        this.title = title;
    }

    public HttpStatus status() {
        return status;
    }

    public String title() {
        return title;
    }
}
