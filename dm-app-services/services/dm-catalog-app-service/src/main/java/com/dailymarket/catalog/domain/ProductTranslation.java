package com.dailymarket.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * Read-only mapping of product_translations, used for "name in any language" filters in criteria queries.
 * Writes go through {@link com.dailymarket.catalog.repository.TranslationRepository}.
 */
@Entity
@Immutable
@Table(name = "product_translations")
@IdClass(ProductTranslation.Key.class)
@Getter
public class ProductTranslation {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Id
    @Column(name = "language_code")
    private String languageCode;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(name = "nutrition_info")
    private String nutritionInfo;

    @Column(name = "serving_suggestion")
    private String servingSuggestion;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Key implements Serializable {
        private Long productId;
        private String languageCode;
    }
}
