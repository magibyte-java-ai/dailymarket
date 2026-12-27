package com.dailymarket.catalog.dto;

import java.util.List;

/** admin.products.bulkImport result (frontend ImportResult). {@code jobId}: the product_import_jobs row. */
public record ImportResult(Long jobId, int created, int updated, List<Failure> failed) {
    public record Failure(int line, List<String> errors) {}
}