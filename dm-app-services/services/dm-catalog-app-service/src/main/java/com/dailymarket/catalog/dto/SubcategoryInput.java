package com.dailymarket.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Map;

/** admin.subcategories.save */
public record SubcategoryInput(
        @NotBlank(message = "Subcategory name is required.") @Size(max = 40, message = "Subcategory name must be 40 characters or fewer.") String label,
        @Pattern(regexp = "^[a-z0-9-]+$", message = "Use lower-case letters, digits and dashes.") String slug,
        Map<String, String> i18n) {}