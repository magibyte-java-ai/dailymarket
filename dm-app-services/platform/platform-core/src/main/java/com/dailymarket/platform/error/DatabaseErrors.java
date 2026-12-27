package com.dailymarket.platform.error;

import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns PostgreSQL errors into API errors, so the rules enforced by the database (CHECK constraints,
 * exclusion constraints and the ledger triggers) reach the client as proper 4xx problems.
 *
 * <ul>
 *   <li>Trigger errors are raised as {@code check_violation} with a message "REASON: detail", e.g.
 *       "OVER_REFUND: you can refund up to 12.00" → 422 BUSINESS_RULE, reason OVER_REFUND.</li>
 *   <li>Named constraints can be mapped to a reason/message with {@code dm.errors.constraints.<name>=REASON|message}
 *       (e.g. {@code uq_reviews_product_customer=ALREADY_REVIEWED|You've already reviewed this product}).</li>
 *   <li>Other unique violations → 409 CONFLICT; other CHECK violations → 400 VALIDATION_FAILED;
 *       FK violations → 409 CONFLICT (REFERENCED); serialization failures and deadlocks → 409 RETRY;
 *       lock and statement timeouts → 503.</li>
 * </ul>
 */
public class DatabaseErrors {

    private static final Pattern REASON = Pattern.compile("^([A-Z][A-Z0-9_]{2,})(?::\\s*(.*))?$");
    private static final Pattern CONSTRAINT = Pattern.compile("constraint \"([^\"]+)\"");

    private final Map<String, String> constraintMessages;

    public DatabaseErrors(Map<String, String> constraintMessages) {
        this.constraintMessages = constraintMessages == null ? Map.of() : constraintMessages;
    }

    public Optional<ApiException> translate(Throwable ex) {
        SQLException sql = findSqlException(ex);
        if (sql == null || sql.getSQLState() == null) return Optional.empty();
        String state = sql.getSQLState();
        String message = firstLine(sql.getMessage());
        String constraint = constraintName(sql.getMessage());

        if (constraint != null && constraintMessages.containsKey(constraint)) {
            String[] parts = constraintMessages.get(constraint).split("\\|", 2);
            ErrorCode code = state.equals("23505") ? ErrorCode.CONFLICT : ErrorCode.BUSINESS_RULE;
            return Optional.of(new ApiException(code, parts[0], parts.length > 1 ? parts[1] : parts[0]));
        }
        return Optional.ofNullable(switch (state) {
            case "23514", "P0001" -> {
                Matcher m = REASON.matcher(message);
                if (m.matches()) {
                    yield ApiException.businessRule(m.group(1), m.group(2) == null ? m.group(1) : m.group(2));
                }
                yield new ApiException(ErrorCode.VALIDATION_FAILED, "CHECK_VIOLATION",
                        "A value is not allowed" + (constraint == null ? "" : " (" + constraint + ")"));
            }
            case "23P01" -> ApiException.businessRule("OVERLAPS",
                    "This overlaps an existing entry" + (constraint == null ? "" : " (" + constraint + ")"));
            case "23505" -> ApiException.conflict("ALREADY_EXISTS",
                    "This already exists" + (constraint == null ? "" : " (" + constraint + ")"));
            case "23503" -> ApiException.conflict("REFERENCED",
                    "This is linked to other records" + (constraint == null ? "" : " (" + constraint + ")"));
            case "23502" -> new ApiException(ErrorCode.VALIDATION_FAILED, "REQUIRED", message);
            case "40001", "40P01" -> ApiException.conflict("RETRY", "Someone else changed this at the same time. Please retry.");
            case "55P03", "57014" -> new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "BUSY", "The system is busy. Please retry.");
            default -> null;
        });
    }

    private static SQLException findSqlException(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException s) return s;
            if (t.getCause() == t) break;
        }
        return null;
    }

    private static String firstLine(String message) {
        if (message == null) return "";
        String line = message.split("\\R", 2)[0].trim();
        return line.startsWith("ERROR: ") ? line.substring(7).trim() : line;
    }

    private static String constraintName(String message) {
        if (message == null) return null;
        Matcher m = CONSTRAINT.matcher(message);
        return m.find() ? m.group(1) : null;
    }
}
