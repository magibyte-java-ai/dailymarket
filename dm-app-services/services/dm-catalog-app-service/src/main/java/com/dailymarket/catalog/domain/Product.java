package com.dailymarket.catalog.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * The catalogue write model. category_id + subcategory_id form a composite FK to subcategories (the subcategory
 * must belong to the category); both are mapped as plain many-to-one associations.
 */
@Entity
@Table(name = "products")
@Getter
@Setter
public class Product extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "citext")
    private String slug;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "subcategory_id", nullable = false)
    private Subcategory subcategory;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "vendor_id", nullable = false)
    private Vendor vendor;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(name = "nutrition_info")
    private String nutritionInfo;

    @Column(name = "serving_suggestion")
    private String servingSuggestion;

    /** Product.info.storage (V4). */
    @Column(name = "storage_info")
    private String storageInfo;

    /** Card placeholder emoji and tile tint (V4). */
    private String emoji;

    private String tint;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> specs = new LinkedHashMap<>();

    @Column(name = "is_weighed", nullable = false)
    private boolean weighed;

    @Column(name = "weight_step_grams")
    private Integer weightStepGrams;

    @Column(name = "max_weight_options")
    private Short maxWeightOptions;

    @Column(name = "weight_hold_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal weightHoldPercent = new BigDecimal("10.00");

    @Column(name = "compare_at_price", precision = 12, scale = 2)
    private BigDecimal compareAtPrice;

    @Column(name = "is_new", nullable = false)
    private boolean newArrival;

    @Column(name = "tax_class")
    private String taxClass;

    @Column(nullable = false)
    private ProductStatus status = ProductStatus.ACTIVE;

    @Column(nullable = false)
    private ProductSource source = ProductSource.ADDED;

    @ManyToMany
    @JoinTable(name = "product_tags",
            joinColumns = @JoinColumn(name = "product_id"),
            inverseJoinColumns = @JoinColumn(name = "tag_id"))
    private Set<Tag> tags = new LinkedHashSet<>();

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    private List<ProductVariant> variants = new ArrayList<>();

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<ProductImage> images = new ArrayList<>();
}
