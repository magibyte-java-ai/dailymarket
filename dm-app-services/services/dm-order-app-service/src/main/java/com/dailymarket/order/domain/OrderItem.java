package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** order_items: the product, size and price as bought (a historical fact, never re-read from the catalogue). */
@Entity
@Table(name = "order_items")
@Getter
@Setter
@NoArgsConstructor
public class OrderItem extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "line_number", nullable = false)
    private Short lineNumber;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(name = "variant_id", nullable = false)
    private Long variantId;

    @Column(name = "product_slug", nullable = false, columnDefinition = "citext")
    private String productSlug;

    @Column(name = "sku", nullable = false, columnDefinition = "citext")
    private String sku;

    @Column(name = "product_name", nullable = false)
    private String productName;

    @Column(name = "variant_label", nullable = false)
    private String variantLabel;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "unit_options_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitOptionsPrice = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "tax_class", nullable = false)
    private String taxClass = "exempt";

    @Column(name = "tax_rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRatePercent = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineTotal;

    @Column(name = "is_weighed", nullable = false)
    private boolean weighed;

    @Column(name = "estimated_grams")
    private Integer estimatedGrams;

    @Column(name = "actual_grams")
    private Integer actualGrams;

    @Column(name = "final_line_total", precision = 12, scale = 2)
    private BigDecimal finalLineTotal;

    @Column(name = "substitution_preference", nullable = false)
    private Substitution substitutionPreference;

    @Column(name = "outcome", nullable = false)
    private ItemOutcome outcome = ItemOutcome.PENDING;

    @Column(name = "substitute_name")
    private String substituteName;

    @Column(name = "is_reviewed", nullable = false)
    private boolean reviewed;

    /** The amount this line costs now: the packed amount if known, otherwise the checkout line total. */
    public BigDecimal currentTotal() {
        return finalLineTotal != null ? finalLineTotal : lineTotal;
    }
}
