package com.dailymarket.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

/** View product_cards: one row per product for listings, search results and the admin table. */
@Entity
@Immutable
@Table(name = "product_cards")
@Getter
public class ProductCard {

    @Id
    private Long id;

    @Column(columnDefinition = "citext")
    private String slug;

    private String name;

    @Column(name = "category_slug", columnDefinition = "citext")
    private String categorySlug;

    @Column(name = "subcategory_slug", columnDefinition = "citext")
    private String subcategorySlug;

    @Column(name = "vendor_code", columnDefinition = "citext")
    private String vendorCode;

    @Column(name = "cover_image_key")
    private String coverImageKey;

    @Column(name = "price_from")
    private BigDecimal priceFrom;

    @Column(name = "compare_at_price")
    private BigDecimal compareAtPrice;

    @Column(name = "is_new")
    private boolean newArrival;

    @Column(name = "is_weighed")
    private boolean weighed;

    private ProductStatus status;

    private ProductSource source;

    @Column(name = "is_on_sale")
    private boolean onSale;

    @Column(name = "has_options")
    private boolean hasOptions;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;
}
