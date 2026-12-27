package com.dailymarket.catalog.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.io.Serializable;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Which option groups a product offers. */
@Entity
@Table(name = "product_option_groups")
@IdClass(ProductOptionGroup.Key.class)
@Getter
@Setter
@NoArgsConstructor
public class ProductOptionGroup extends AuditedEntity {

    @Id
    @Column(name = "product_id")
    private Long productId;

    @Id
    @Column(name = "option_group_id")
    private Long optionGroupId;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    public ProductOptionGroup(Long productId, Long optionGroupId, int sortOrder) {
        this.productId = productId;
        this.optionGroupId = optionGroupId;
        this.sortOrder = sortOrder;
    }

    @lombok.Data
    @NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class Key implements Serializable {
        private Long productId;
        private Long optionGroupId;
    }
}
