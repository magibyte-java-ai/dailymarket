package com.dailymarket.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.catalog.config.MediaProperties;
import com.dailymarket.catalog.domain.Product;
import com.dailymarket.catalog.domain.ProductSource;
import com.dailymarket.catalog.domain.ProductStatus;
import com.dailymarket.catalog.dto.ProductInput;
import com.dailymarket.catalog.repository.*;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.catalog.dto.ProductBulkResult;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ProductAdminServiceTest {

    @Mock ProductRepository products;
    @Mock ProductCardRepository cards;
    @Mock ProductVariantRepository variants;
    @Mock CategoryRepository categories;
    @Mock SubcategoryRepository subcategories;
    @Mock VendorRepository vendors;
    @Mock TagRepository tags;
    @Mock MediaAssetRepository media;
    @Mock OptionGroupRepository groups;
    @Mock ProductOptionGroupRepository productGroups;
    @Mock ProductOptionChoiceRepository productChoices;
    @Mock TranslationRepository translations;
    @Mock ProductReadService read;
    @Mock CatalogEventPublisher events;
    @Mock AdminAudit audit;

    ProductAdminService service;

    @BeforeEach
    void setUp() {
        service = new ProductAdminService(products, cards, variants, categories, subcategories, vendors, tags, media, groups,
                productGroups, productChoices, translations, read, events, audit,
                new MediaProperties("local", "./var", "https://cdn.test/", org.springframework.util.unit.DataSize.ofMegabytes(5), null));
        when(categories.findAllWithSubcategories()).thenReturn(List.of());
    }

    private static Product product(String slug, ProductSource source) {
        Product p = new Product();
        p.setSlug(slug);
        p.setName(slug);
        p.setSource(source);
        p.setStatus(ProductStatus.ACTIVE);
        return p;
    }

    @Test
    void demoProductsCannotBeDeleted() {
        when(products.findBySlug("wild-grouper")).thenReturn(Optional.of(product("wild-grouper", ProductSource.DEMO)));
        assertThatThrownBy(() -> service.delete("Wild-Grouper"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("BUILT_IN");
        verify(products, never()).delete(any());
    }

    @Test
    void deletePublishesEventAndAudit() {
        Product p = product("test-fish", ProductSource.ADDED);
        when(products.findBySlug("test-fish")).thenReturn(Optional.of(p));
        service.delete("test-fish");
        verify(events).productChanged(p, true);
        verify(audit).record(eq("product.delete"), eq("product"), eq("test-fish"), anyString());
        verify(products).delete(p);
    }

    @Test
    void bulkStatusReportsFailedIdsAndAppliesTheRest() {
        Product p = product("a", ProductSource.DEMO);
        when(products.findBySlug("a")).thenReturn(Optional.of(p));
        when(products.findBySlug("missing")).thenReturn(Optional.empty());
        ProductBulkResult r = service.bulk("status", "archived", List.of("a", "missing"));
        assertThat(r.ok()).containsExactly("a");
        assertThat(r.failed()).singleElement().satisfies(f -> {
            assertThat(f.id()).isEqualTo("missing");
            assertThat(f.reason()).isEqualTo("NOT_FOUND");
        });
        assertThat(p.getStatus()).isEqualTo(ProductStatus.ARCHIVED);
        assertThat(p.getSource()).isEqualTo(ProductSource.EDITED);
        verify(events).productChanged(p, false);
        verify(audit).record(eq("product.bulk_status"), eq("product"), eq("bulk"), anyString(), anyMap());
    }

    @Test
    void bulkDeleteSkipsDemoProducts() {
        when(products.findBySlug("demo")).thenReturn(Optional.of(product("demo", ProductSource.DEMO)));
        ProductBulkResult r = service.bulk("delete", null, List.of("demo"));
        assertThat(r.ok()).isEmpty();
        assertThat(r.failed().getFirst().reason()).isEqualTo("BUILT_IN");
    }

    @Test
    void bulkChecksTheRequest() {
        assertThatThrownBy(() -> service.bulk("delete", null, List.of()))
                .isInstanceOf(ApiException.class).extracting("fields").asString().contains("Select at least one product.");
        assertThatThrownBy(() -> service.bulk("status", "gone", List.of("a")))
                .isInstanceOf(ApiException.class).extracting("fields").asString().contains("Unknown status.");
    }

    @Test
    void creatingATakenIdIsAConflict() {
        when(products.existsBySlug("wild-grouper")).thenReturn(true);
        ProductInput in = new ProductInput("wild-grouper", "Wild Grouper", null, null, "fish", "whole-fish", null, null, null, null,
                List.of("med_x"), null, true, 20, List.of(new ProductInput.VariantInput(null, null, 500, new BigDecimal("39.00"), null, 5, null)),
                null, null, false, "active");
        assertThatThrownBy(() -> service.save("new", in, ProductSource.ADDED, true, false))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("ID_TAKEN");
    }

    @Test
    void invalidProductIsRefusedWithFieldMessages() {
        ProductInput in = new ProductInput(null, "Sea bream", null, null, "fish", "whole-fish", null, null, null, null,
                List.of(), null, false, null, List.of(new ProductInput.VariantInput(null, "", null, BigDecimal.ZERO, null, -1, null)),
                null, null, false, "active");
        assertThatThrownBy(() -> service.save("new", in, ProductSource.ADDED, true, false))
                .isInstanceOf(ApiException.class).extracting("fields").asString()
                .contains("Add at least one product photo.", "Choose a category.", "Size 1: label is required.",
                        "Size 1: price must be more than 0.", "Size 1: stock must be a whole number.");
    }
}