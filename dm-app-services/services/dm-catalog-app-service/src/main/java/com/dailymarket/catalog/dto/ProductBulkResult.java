package com.dailymarket.catalog.dto;

import java.util.List;

/**
 * admin.products.bulk result (frontend BulkResult): the ids that were changed and, per refused id, the reason
 * (NOT_FOUND, BUILT_IN) and a message.
 */
public record ProductBulkResult(List<String> ok, List<Failure> failed) {
    public record Failure(String id, String reason, String message) {}
}