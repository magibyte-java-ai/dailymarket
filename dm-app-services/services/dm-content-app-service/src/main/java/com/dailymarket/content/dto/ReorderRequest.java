package com.dailymarket.content.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/** admin.banners.reorder: {"order": ["fresh-catch", "weekly-deals"]} (response has the same shape). */
public record ReorderRequest(@NotEmpty List<@NotBlank String> order) {}