package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Append-only money ledger. The trigger trg_payment_transactions_limits refuses over-capture/void/refund. */
@Entity
@Table(name = "payment_transactions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentTransaction extends CreatedAtEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_intent_id", nullable = false, updatable = false)
    private Long paymentIntentId;

    @Column(name = "transaction_type", nullable = false, updatable = false)
    private TransactionType transactionType;

    @Column(name = "amount", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "reference_type", nullable = false, updatable = false)
    private ReferenceType referenceType;

    @Column(name = "reference_id", nullable = false, updatable = false)
    private String referenceId;

    @Column(name = "gateway_reference", updatable = false)
    private String gatewayReference;

    public PaymentTransaction(Long paymentIntentId, TransactionType type, BigDecimal amount,
                              ReferenceType referenceType, String referenceId, String gatewayReference) {
        this.paymentIntentId = paymentIntentId;
        this.transactionType = type;
        this.amount = amount;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.gatewayReference = gatewayReference;
    }
}
