package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One payment per order. {@code currency} is not mapped: the column defaults to MYR and a CHECK allows nothing else.
 */
@Entity
@Table(name = "payment_intents")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentIntent extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false, updatable = false)
    private Long orderId;

    @Column(name = "order_number", nullable = false, updatable = false, columnDefinition = "citext")
    private String orderNumber;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "payment_method", nullable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "payment_provider_id")
    private Long paymentProviderId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "weight_hold_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal weightHoldAmount = BigDecimal.ZERO;

    @Column(name = "status", nullable = false)
    private IntentStatus status = IntentStatus.CREATED;

    @Column(name = "gateway_transaction_id")
    private String gatewayTransactionId;

    @Column(name = "paid_at")
    private OffsetDateTime paidAt;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    public PaymentIntent(Long orderId, String orderNumber, Long customerId) {
        this.orderId = orderId;
        this.orderNumber = orderNumber;
        this.customerId = customerId;
    }

    /** What the gateway is asked to authorise: card payments add the weight hold for items sold by weight. */
    public BigDecimal gatewayAmount() {
        return paymentMethod == PaymentMethod.CARD ? amount.add(weightHoldAmount) : amount;
    }

    public boolean isSettled() {
        return switch (status) {
            case AUTHORIZED, PAID, PARTIALLY_REFUNDED, REFUNDED, COD_DUE, COD_COLLECTED -> true;
            default -> false;
        };
    }
}
