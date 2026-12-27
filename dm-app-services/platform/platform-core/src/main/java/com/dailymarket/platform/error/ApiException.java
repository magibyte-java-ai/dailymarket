package com.dailymarket.platform.error;

import java.util.Map;

/**
 * Throw from services to return a specific API error. Rendered as an RFC 7807 problem detail with the
 * extra members {@code code}, {@code reason} and (for validation) {@code fields}.
 *
 * <pre>
 * throw ApiException.notFound("product", slug);
 * throw ApiException.businessRule("OUT_OF_STOCK", "Only 3 left");
 * throw ApiException.validation("postcode", "Postcode should be 5 digits");
 * </pre>
 */
public class ApiException extends RuntimeException {

    private final ErrorCode code;
    private final String reason;
    private final Map<String, String> fields;

    public ApiException(ErrorCode code, String reason, String message, Map<String, String> fields) {
        super(message);
        this.code = code;
        this.reason = reason;
        this.fields = fields == null ? Map.of() : Map.copyOf(fields);
    }

    public ApiException(ErrorCode code, String reason, String message) {
        this(code, reason, message, null);
    }

    public static ApiException notFound(String entity, Object id) {
        return new ApiException(ErrorCode.NOT_FOUND, "NOT_FOUND", entity + " " + id + " was not found");
    }

    public static ApiException businessRule(String reason, String message) {
        return new ApiException(ErrorCode.BUSINESS_RULE, reason, message);
    }

    public static ApiException conflict(String reason, String message) {
        return new ApiException(ErrorCode.CONFLICT, reason, message);
    }

    public static ApiException validation(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "VALIDATION_FAILED", message, Map.of(field, message));
    }

    public static ApiException validation(Map<String, String> fields) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "VALIDATION_FAILED", "Some fields need fixing", fields);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(ErrorCode.FORBIDDEN, "FORBIDDEN", message);
    }

    public static ApiException unauthenticated(String message) {
        return new ApiException(ErrorCode.UNAUTHENTICATED, "UNAUTHENTICATED", message);
    }

    public static ApiException unavailable(String dependency) {
        return new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                dependency + " is temporarily unavailable. Please try again.");
    }

    public ErrorCode code() {
        return code;
    }

    public String reason() {
        return reason;
    }

    public Map<String, String> fields() {
        return fields;
    }
}
