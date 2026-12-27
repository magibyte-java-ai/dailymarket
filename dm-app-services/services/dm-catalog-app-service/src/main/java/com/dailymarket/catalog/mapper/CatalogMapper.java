package com.dailymarket.catalog.mapper;

import com.dailymarket.catalog.domain.ProductVariant;
import com.dailymarket.catalog.dto.ProductSnapshot;
import com.dailymarket.catalog.dto.VariantView;
import java.math.BigDecimal;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Entity → DTO mappings that need no translation context. */
@Mapper
public interface CatalogMapper {

    /** Stock is filled in later from dm-inventory-app-service. */
    @Mapping(target = "pk", source = "id")
    @Mapping(target = "id", source = "code")
    @Mapping(target = "compareAt", source = "compareAtPrice")
    @Mapping(target = "stock", ignore = true)
    VariantView toVariantView(ProductVariant variant);

    @Mapping(target = "variantId", source = "variant.id")
    @Mapping(target = "code", source = "variant.code")
    @Mapping(target = "label", source = "variant.label")
    @Mapping(target = "grams", source = "variant.grams")
    @Mapping(target = "price", source = "variant.price")
    @Mapping(target = "sku", source = "variant.sku")
    @Mapping(target = "pricePoint", source = "variant.pricePoint")
    @Mapping(target = "compareAt", source = "compareAt")
    ProductSnapshot.Variant toSnapshotVariant(ProductVariant variant, BigDecimal compareAt);
}
