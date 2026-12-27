package com.dailymarket.delivery.domain;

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

/** standard, express, scheduled, special, pickup. */
@Entity
@Table(name = "delivery_methods")
@Getter
@Setter
@NoArgsConstructor
public class DeliveryMethod extends AuditedEntity {

    public static final String STANDARD = "standard";
    public static final String EXPRESS = "express";
    public static final String SCHEDULED = "scheduled";
    public static final String SPECIAL = "special";
    public static final String PICKUP = "pickup";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "citext")
    private String code;

    /** delivery or collect. */
    @Column(name = "method_group", nullable = false)
    private String methodGroup;

    @Column(nullable = false)
    private String name;

    private String description;

    @Column(name = "base_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal baseFee;

    @Column(name = "free_delivery_threshold", precision = 12, scale = 2)
    private BigDecimal freeDeliveryThreshold;

    @Column(name = "is_enabled", nullable = false)
    private boolean enabled;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder;

    public boolean isCollect() {
        return "collect".equals(methodGroup);
    }

    /** Methods booked into a time slot (and so into slot_capacities). */
    public boolean isSlotted() {
        return SCHEDULED.equals(code) || SPECIAL.equals(code) || PICKUP.equals(code);
    }
}