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
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;

/** coupons: promo codes (API Promo / Coupon). */
@Entity
@Table(name = "coupons")
@Getter
@Setter
public class Coupon extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", nullable = false, columnDefinition = "citext")
    private String code;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "label", nullable = false)
    private String label;

    @Column(name = "discount_type", nullable = false)
    private DiscountType discountType;

    @Column(name = "discount_value", nullable = false, precision = 10, scale = 2)
    private BigDecimal discountValue = BigDecimal.ZERO;

    @Column(name = "max_discount", precision = 12, scale = 2)
    private BigDecimal maxDiscount;

    @Column(name = "min_spend", nullable = false, precision = 12, scale = 2)
    private BigDecimal minSpend = BigDecimal.ZERO;

    @Column(name = "max_uses_per_customer", nullable = false)
    private Integer maxUsesPerCustomer = 1;

    @Column(name = "max_uses_total")
    private Integer maxUsesTotal;

    @Column(name = "is_first_order_only", nullable = false)
    private boolean firstOrderOnly;

    @Column(name = "starts_on")
    private LocalDate startsOn;

    @Column(name = "expires_on", nullable = false)
    private LocalDate expiresOn;

    @Column(name = "is_built_in", nullable = false)
    private boolean builtIn;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @ElementCollection
    @CollectionTable(name = "coupon_translations", joinColumns = @JoinColumn(name = "coupon_id"))
    @MapKeyColumn(name = "language_code")
    @BatchSize(size = 50)
    private Map<String, CouponText> translations = new HashMap<>();

    public String title(String lang) {
        CouponText t = translations.get(lang);
        return t == null ? title : t.getTitle();
    }

    public String label(String lang) {
        CouponText t = translations.get(lang);
        return t == null ? label : t.getLabel();
    }
}
