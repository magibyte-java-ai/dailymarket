package com.dailymarket.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** View order_item_details: order lines with the cut and add-ons flattened (detail, receipt, packing slip). */
@Entity
@Immutable
@Table(name = "order_item_details")
@Getter
@NoArgsConstructor
public class OrderItemDetailView {

    @Id
    private Long id;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "line_number")
    private Short lineNumber;

    @Column(name = "product_slug", columnDefinition = "citext")
    private String productSlug;

    @Column(name = "product_name")
    private String productName;

    @Column(name = "variant_label")
    private String variantLabel;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "cut")
    private String cut;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "addons")
    private String[] addons;

    @Column(name = "quantity")
    private Integer quantity;

    @Column(name = "unit_price", precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "unit_options_price", precision = 12, scale = 2)
    private BigDecimal unitOptionsPrice;

    @Column(name = "line_total", precision = 12, scale = 2)
    private BigDecimal lineTotal;

    @Column(name = "is_weighed")
    private Boolean weighed;

    @Column(name = "estimated_grams")
    private Integer estimatedGrams;

    @Column(name = "actual_grams")
    private Integer actualGrams;

    @Column(name = "final_line_total", precision = 12, scale = 2)
    private BigDecimal finalLineTotal;

    @Column(name = "substitution_preference")
    private Substitution substitutionPreference;

    @Column(name = "outcome")
    private ItemOutcome outcome;

    @Column(name = "substitute_name")
    private String substituteName;

    @Column(name = "is_reviewed")
    private Boolean reviewed;
}
