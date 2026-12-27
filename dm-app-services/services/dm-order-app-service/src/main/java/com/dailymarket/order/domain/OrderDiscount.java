package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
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

/** order_discounts (append-only): savings shown on the receipt (Totals.promotions + the coupon). */
@Entity
@Table(name = "order_discounts")
@Getter
@Setter
@NoArgsConstructor
public class OrderDiscount extends CreatedAtEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "source", nullable = false)
    private String source;                  // promotion | coupon

    @Column(name = "reference_code", nullable = false, columnDefinition = "citext")
    private String referenceCode;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    public static OrderDiscount of(Long orderId, String source, String code, String name, BigDecimal amount) {
        OrderDiscount d = new OrderDiscount();
        d.orderId = orderId;
        d.source = source;
        d.referenceCode = code;
        d.name = name;
        d.amount = amount;
        return d;
    }
}
