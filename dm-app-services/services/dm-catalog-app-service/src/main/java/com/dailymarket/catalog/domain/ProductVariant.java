package com.dailymarket.catalog.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "product_variants")
@Getter
@Setter
public class ProductVariant extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    /** Read-only copy of the FK, handy for batch loading without touching the association. */
    @Column(name = "product_id", insertable = false, updatable = false)
    private Long productId;

    @Column(nullable = false, columnDefinition = "citext")
    private String code;

    @Column(nullable = false, columnDefinition = "citext")
    private String sku;

    @Column(nullable = false)
    private String label;

    private Integer grams;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    /** Per-size was-price (V4); null = the product's compare-at price applies. */
    @Column(name = "compare_at_price", precision = 12, scale = 2)
    private BigDecimal compareAtPrice;

    @Column(name = "is_price_point", nullable = false)
    private boolean pricePoint = true;

    private String barcode;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
