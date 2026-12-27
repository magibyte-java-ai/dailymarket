package com.dailymarket.payment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** Read-only view payment_balances: running totals per payment. */
@Entity
@Immutable
@Table(name = "payment_balances")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentBalance {

    @Id
    @Column(name = "payment_intent_id")
    private Long paymentIntentId;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "order_number", columnDefinition = "citext")
    private String orderNumber;

    @Column(name = "payment_method")
    private PaymentMethod paymentMethod;

    @Column(name = "status")
    private IntentStatus status;

    @Column(name = "amount", precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "authorized_amount")
    private BigDecimal authorizedAmount;

    @Column(name = "collected_amount")
    private BigDecimal collectedAmount;

    @Column(name = "refunded_amount")
    private BigDecimal refundedAmount;

    @Column(name = "refundable_amount")
    private BigDecimal refundableAmount;
}
