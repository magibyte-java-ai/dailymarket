package com.dailymarket.platform.web;

import java.util.List;

/**
 * Result of a bulk admin operation (bulk delete, bulk status change, CSV import). Valid rows are applied;
 * failed rows are reported by index so the admin table can highlight them.
 */
public record BulkResult(int requested, int succeeded, List<RowError> errors) {

    public record RowError(int index, String id, String code, String message) {}

    public static BulkResult of(int requested, List<RowError> errors) {
        return new BulkResult(requested, requested - errors.size(), List.copyOf(errors));
    }
}
