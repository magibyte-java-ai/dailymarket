package com.dailymarket.catalog.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** POST /internal/products/by-ids */
public record ByIdsRequest(@NotNull @Size(max = 500) List<Long> ids) {}