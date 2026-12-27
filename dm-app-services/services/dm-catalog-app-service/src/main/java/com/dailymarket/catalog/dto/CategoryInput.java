package com.dailymarket.catalog.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;

/**
 * admin.categories.save. {@code i18n} = {"zh": "鱼", "ms": "Ikan"}. {@code subcategories} lists labels to make sure
 * exist (missing ones are added; removing one is admin.subcategories.delete).
 */
public record CategoryInput(
        @NotBlank(message = "Category name is required.") @Size(max = 40, message = "Category name must be 40 characters or fewer.") String label,
        @Pattern(regexp = "^[a-z0-9-]+$", message = "Use lower-case letters, digits and dashes.") String slug,
        @Size(max = 16) String emoji,
        String image,
        @Pattern(regexp = "exempt|sst", message = "Tax class is exempt or sst.") String taxClass,
        @Min(0) @Max(10000) Integer sortOrder,
        Boolean active,
        Map<String, String> i18n,
        List<@NotBlank @Size(max = 80) String> subcategories) {}