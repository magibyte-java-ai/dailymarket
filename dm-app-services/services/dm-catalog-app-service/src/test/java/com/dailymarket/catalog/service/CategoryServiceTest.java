package com.dailymarket.catalog.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.catalog.config.MediaProperties;
import com.dailymarket.catalog.domain.Category;
import com.dailymarket.catalog.dto.CategoryInput;
import com.dailymarket.catalog.repository.CategoryRepository;
import com.dailymarket.catalog.repository.ProductRepository;
import com.dailymarket.catalog.repository.SubcategoryRepository;
import com.dailymarket.catalog.repository.TranslationRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock CategoryRepository categories;
    @Mock SubcategoryRepository subcategories;
    @Mock ProductRepository products;
    @Mock TranslationRepository translations;
    @Mock CatalogEventPublisher events;
    @Mock AdminAudit audit;
    CategoryService service;

    @BeforeEach
    void setUp() {
        service = new CategoryService(categories, subcategories, products, translations, events, audit,
                new MediaProperties("local", "./var", "https://cdn.test/", org.springframework.util.unit.DataSize.ofMegabytes(5), null));
    }

    @Test
    void cannotDeleteACategoryWithProducts() {
        Category fish = new Category();
        fish.setSlug("fish");
        fish.setName("Fish");
        when(categories.findBySlug("fish")).thenReturn(Optional.of(fish));
        when(products.countByCategoryId(any())).thenReturn(2L);
        assertThatThrownBy(() -> service.delete("fish"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("NOT_EMPTY");
        verify(categories, never()).delete(any());
    }

    @Test
    void newCategoryWithAnExistingNameIsNameTaken() {
        Category other = new Category();
        other.setId(1L);
        other.setSlug("fish");
        other.setName("Fish");
        when(categories.findBySlug("seafood")).thenReturn(Optional.empty());
        when(categories.findByNameInsensitive("Fish")).thenReturn(Optional.of(other));
        assertThatThrownBy(() -> service.save("new", new CategoryInput("Fish", "seafood", null, null, null, null, null, null, null)))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("NAME_TAKEN");
    }

    @Test
    void theLastCategoryCannotBeDeleted() {
        Category fish = new Category();
        fish.setSlug("fish");
        fish.setName("Fish");
        when(categories.findBySlug("fish")).thenReturn(Optional.of(fish));
        when(products.countByCategoryId(any())).thenReturn(0L);
        when(categories.count()).thenReturn(1L);
        assertThatThrownBy(() -> service.delete("fish"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("LAST_CATEGORY");
        verify(categories, never()).delete(any());
    }

    @Test
    void aNewCategoryNeedsASubcategory() {
        when(categories.findBySlug(any())).thenReturn(Optional.empty());
        when(categories.findByNameInsensitive("Seafood")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.save("new", new CategoryInput("Seafood", null, null, null, null, null, null, null, java.util.List.of(" "))))
                .isInstanceOf(ApiException.class).extracting("fields").asString().contains("Add at least one subcategory. Products need one.");
    }

    @Test
    void theLastSubcategoryCannotBeDeleted() {
        Category fish = new Category();
        fish.setId(1L);
        fish.setSlug("fish");
        fish.setName("Fish");
        com.dailymarket.catalog.domain.Subcategory whole = new com.dailymarket.catalog.domain.Subcategory();
        whole.setSlug("whole-fish");
        whole.setName("Whole Fish");
        fish.getSubcategories().add(whole);
        when(categories.findBySlug("fish")).thenReturn(Optional.of(fish));
        when(subcategories.findByCategoryIdAndSlug(1L, "whole-fish")).thenReturn(Optional.of(whole));
        assertThatThrownBy(() -> service.deleteSubcategory("fish", "whole-fish"))
                .isInstanceOf(ApiException.class).extracting("reason").isEqualTo("LAST_SUBCATEGORY");
    }
}