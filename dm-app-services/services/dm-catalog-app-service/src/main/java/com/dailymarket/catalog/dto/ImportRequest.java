package com.dailymarket.catalog.dto;

import jakarta.validation.constraints.Size;

/**
 * admin.products.bulkImport: the CSV text and whether existing ids may be overwritten. Format: the prototype's 24
 * columns (see com.dailymarket.catalog.service.CsvImportRules.COLUMNS); name, category, price and stock required.
 */
public record ImportRequest(boolean updateExisting, @Size(max = 2_000_000) String csv) {}