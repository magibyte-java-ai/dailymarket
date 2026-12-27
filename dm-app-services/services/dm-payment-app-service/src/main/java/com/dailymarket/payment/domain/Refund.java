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

/** RefundRecord { id "RF-466123", amount, to, reason, status }. One per (reference_type, reference_id). */
@Entity
@Table(name = "refunds")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Refund extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "refund_number", nullable = false, updatable = false, columnDefinition = "citext")
    private String refundNumber;

    @Column(name = "payment_intent_id", nullable = false, updatable = false)
    private Long paymentIntentId;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "destination", nullable = false)
    private RefundDestination destination;

    @Column(name = "reason", nullable = false)
    private String reason;

    @Column(name = "reference_type", nullable = false, updatable = false)
    private ReferenceType referenceType;

    @Column(name = "reference_id", nullable = false, updatable = false)
    private String referenceId;

    @Column(name = "status", nullable = false)
    private RefundStatus status = RefundStatus.PROCESSING;

    @Column(name = "requested_by_staff_id")
    private Long requestedByStaffId;

    @Column(name = "gateway_reference")
    private String gatewayReference;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    public Refund(String refundNumber, Long paymentIntentId, BigDecimal amount, RefundDestination destination, String reason,
                  ReferenceType referenceType, String referenceId, Long requestedByStaffId) {
        this.refundNumber = refundNumber;
        this.paymentIntentId = paymentIntentId;
        this.amount = amount;
        this.destination = destination;
        this.reason = reason;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
        this.requestedByStaffId = requestedByStaffId;
    }

    public void complete(String gatewayReference) {
        this.status = RefundStatus.COMPLETED;
        this.gatewayReference = gatewayReference;
        this.completedAt = OffsetDateTime.now();
    }
}
