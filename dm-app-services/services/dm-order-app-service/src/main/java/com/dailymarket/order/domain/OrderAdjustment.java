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

/** order_adjustments (append-only): packing result or goodwill change. Negative amount = customer is owed money. */
@Entity
@Table(name = "order_adjustments")
@Getter
@Setter
@NoArgsConstructor
public class OrderAdjustment extends CreatedAtEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_item_id")
    private Long orderItemId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "charged_from_hold", nullable = false, precision = 12, scale = 2)
    private BigDecimal chargedFromHold = BigDecimal.ZERO;

    @Column(name = "settlement", nullable = false)
    private String settlement;              // refund | hold_capture | cod_amount | none

    @Column(name = "note", nullable = false)
    private String note;

    @Column(name = "staff_member_id")
    private Long staffMemberId;

    @Column(name = "staff_name")
    private String staffName;
}
