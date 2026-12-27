package com.dailymarket.catalog.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * admin.products.save body: the editor's product (frontend admin-catalog/types ProductInput).
 * <ul>
 *   <li>{@code weighed: true}: {@code variants} are the priced weights (e.g. 500 g and 1 kg); the server expands
 *       them into {@code maxOptions} sizes in 50 g steps, priced in between and rounded to 10 sen
 *       ({@link com.dailymarket.catalog.service.WeightRules}).</li>
 *   <li>{@code weighed: false}: {@code variants} are the fixed sizes / packs; a size's id is made from its label.</li>
 * </ul>
 * {@code images} are the URLs returned by admin.media.upload (or "med_…" ids); {@code cutImages} maps a cutting
 * choice label to one of them. {@code stock} per size is saved in dm-inventory-app-service. Business rules and their
 * field-keyed messages ({@code variants.0.price}…) are in {@link com.dailymarket.catalog.service.ProductRules}.
 */
public record ProductInput(
        @Size(max = 80) String id,
        @Size(max = 160, message = "Name must be 160 characters or fewer.") String name,
        Map<String, @Valid Translation> i18n,
        @Size(max = 4000) String description,
        String category,
        String subcategory,
        @Size(max = 16) String emoji,
        List<@Size(max = 60) String> tags,
        Map<String, String> specs,
        @Valid Info info,
        List<String> images,
        Map<String, String> cutImages,
        Boolean weighed,
        Integer maxOptions,
        List<@Valid VariantInput> variants,
        BigDecimal compareAt,
        List<@Valid OptionGroupInput> optionGroups,
        Boolean isNew,
        String status) {

    public record Translation(@Size(max = 160) String name, @Size(max = 4000) String description) {}

    public record Info(@Size(max = 2000) String nutrition, @Size(max = 2000) String served, @Size(max = 2000) String storage) {}

    /** {@code id}: the size id ("500g"); kept on edits so carts stay valid. */
    public record VariantInput(String id, @Size(max = 60) String label, Integer grams, BigDecimal price, BigDecimal compareAt,
                               Integer stock, Boolean active) {}

    public record OptionGroupInput(String id, String label, String type, List<ChoiceInput> choices) {}

    /** A choice is identified by its label (option labels are unique across the library). */
    public record ChoiceInput(String id, String label, BigDecimal price) {}
}
