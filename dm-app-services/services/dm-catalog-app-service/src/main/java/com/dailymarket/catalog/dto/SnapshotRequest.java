package com.dailymarket.catalog.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** POST /internal/products/snapshot */
public record SnapshotRequest(@NotNull @Size(max = 500) List<String> slugs) {}