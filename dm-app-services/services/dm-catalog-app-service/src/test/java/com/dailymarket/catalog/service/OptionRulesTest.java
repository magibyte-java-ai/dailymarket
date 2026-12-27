package com.dailymarket.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.catalog.dto.OptionLibraryGroup;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class OptionRulesTest {

    private static OptionLibraryGroup group(String id, String label, String type, OptionLibraryGroup.Choice... choices) {
        return new OptionLibraryGroup(id, label, type, null, null, List.of(choices));
    }

    private static OptionLibraryGroup.Choice choice(String label, String price) {
        return new OptionLibraryGroup.Choice(null, label, new BigDecimal(price), null, null);
    }

    @Test
    void validLibraryPasses() {
        assertThat(OptionRules.validate(List.of(
                group("cutting", "Cutting Type", "single", choice("Whole Fish", "0"), choice("Fillet", "6")),
                group("new", "Sauces", "multi", choice("Chilli Sauce", "999"))))).isEmpty();
    }

    @Test
    void optionNamesAreUniqueAcrossGroups() {
        assertThat(OptionRules.validate(List.of(
                group("cutting", "Cutting Type", "single", choice("Fillet", "6")),
                group("packaging", "Packaging", "multi", choice("fillet", "1")))))
                .containsEntry("groups.1.choices.0.label", "“fillet” already exists in Cutting Type.");
    }

    @Test
    void pricesAreRm0ToRm999AndNamesAreChecked() {
        assertThat(OptionRules.validate(List.of(group("g", "", "both", choice("", "1000"), choice("Ok", "-1")))))
                .containsEntry("groups.0.label", "Group name is required.")
                .containsEntry("groups.0.type", "Choose how shoppers pick.")
                .containsEntry("groups.0.choices.0.label", "Option name is required.")
                .containsEntry("groups.0.choices.0.price", "Price must be between RM0 and RM999.")
                .containsEntry("groups.0.choices.1.price", "Price must be between RM0 and RM999.");
    }

    @Test
    void groupNamesAndIdsAreUnique() {
        assertThat(OptionRules.validate(List.of(group("a", "Sauces", "multi"), group("b", "sauces", "multi"))))
                .containsEntry("groups.1.label", "“sauces” already exists.");
        assertThat(OptionRules.validate(List.of(group("a", "One", "multi"), group("a", "Two", "multi"))))
                .containsEntry("groups.1.label", "“Two” already exists.");
        assertThat(OptionRules.validate(List.of(group("x", "A name that is far too long for an option group label", "multi"))))
                .containsEntry("groups.0.label", "Group name must be 40 characters or fewer.");
    }
}
