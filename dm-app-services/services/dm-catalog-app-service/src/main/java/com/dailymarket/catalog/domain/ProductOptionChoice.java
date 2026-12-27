package com.dailymarket.catalog.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A choice a product offers and its price for that product ("Half fillet +RM4.00"). */
@Entity
@Table(name = "product_option_choices")
@IdClass(ProductOptionChoice.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class ProductOptionChoice extends AuditedEntity {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Id
    @Column(name = "option_choice_id")
    private Long optionChoiceId;

    @Column(name = "option_group_id", nullable = false)
    private Long optionGroupId;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    public ProductOptionChoice(Long productId, Long optionGroupId, Long optionChoiceId, BigDecimal price) {
        this.productId = productId;
        this.optionGroupId = optionGroupId;
        this.optionChoiceId = optionChoiceId;
        this.price = price;
    }

    @lombok.Data
    @NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class Key implements Serializable {
        private Long productId;
        private Long optionChoiceId;
    }
}
