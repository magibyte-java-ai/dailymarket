package com.dailymarket.catalog.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * admin.options.get/save (frontend LibraryGroup): an option library group with default prices. {@code id} null or
 * "new" = a new group (its id comes from the label). Choices are identified by their label (labels are unique across
 * the whole library); {@code id} on a choice is optional. {@code usage}: how many products offer the group / choice
 * (responses only). Checks and messages are in OptionLibraryService.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OptionLibraryGroup(
        String id,
        String label,
        String type,
        Boolean isCut,
        Map<String, String> i18n,
        List<Choice> choices,
        Long usage) {

    public OptionLibraryGroup(String id, String label, String type, Boolean isCut, Map<String, String> i18n, List<Choice> choices) {
        this(id, label, type, isCut, i18n, choices, null);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Choice(String id, String label, BigDecimal price, Boolean active, Map<String, String> i18n, Long usage) {

        public Choice(String id, String label, BigDecimal price, Boolean active, Map<String, String> i18n) {
            this(id, label, price, active, i18n, null);
        }
    }
}
