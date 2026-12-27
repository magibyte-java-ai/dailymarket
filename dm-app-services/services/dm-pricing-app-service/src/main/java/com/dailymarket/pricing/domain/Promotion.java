package com.dailymarket.pricing.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

/** promotions: automatic promotions (percent | bxgy | threshold), targeted by category or product list. */
@Entity
@Table(name = "promotions")
@Getter
@Setter
public class Promotion extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "slug", nullable = false, columnDefinition = "citext")
    private String slug;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "badge")
    private String badge;

    @Column(name = "promotion_type", nullable = false)
    private PromotionType type;

    @Column(name = "percent_off", precision = 5, scale = 2)
    private BigDecimal percentOff;

    @Column(name = "amount_off", precision = 12, scale = 2)
    private BigDecimal amountOff;

    @Column(name = "min_spend", nullable = false, precision = 12, scale = 2)
    private BigDecimal minSpend = BigDecimal.ZERO;

    @Column(name = "buy_quantity")
    private Short buyQuantity;

    @Column(name = "get_quantity")
    private Short getQuantity;

    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "priority", nullable = false)
    private Integer priority = 100;

    /** null = open-ended start (V4) */
    @Column(name = "starts_at")
    private OffsetDateTime startsAt;

    /** null = never ends (V4) */
    @Column(name = "ends_at")
    private OffsetDateTime endsAt;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @ElementCollection
    @CollectionTable(name = "promotion_products", joinColumns = @JoinColumn(name = "promotion_id"))
    @Column(name = "product_id", nullable = false)
    @BatchSize(size = 50)
    private Set<Long> productIds = new LinkedHashSet<>();

    @ElementCollection
    @CollectionTable(name = "promotion_translations", joinColumns = @JoinColumn(name = "promotion_id"))
    @MapKeyColumn(name = "language_code")
    @BatchSize(size = 50)
    private Map<String, PromotionText> translations = new HashMap<>();

    public String name(String lang) {
        PromotionText t = translations.get(lang);
        return t == null ? name : t.getName();
    }

    public String badge(String lang) {
        PromotionText t = translations.get(lang);
        return t == null || t.getBadge() == null ? badge : t.getBadge();
    }
}
