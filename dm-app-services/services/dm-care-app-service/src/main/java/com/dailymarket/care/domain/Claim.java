package com.dailymarket.care.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A problem report. chk_claims_window: created within 3 days of delivery. No resolution row = open. */
@Entity
@Table(name = "claims")
@Getter
@Setter
@NoArgsConstructor
public class Claim extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "claim_number", nullable = false, columnDefinition = "citext")
    private String claimNumber;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_number", nullable = false, columnDefinition = "citext")
    private String orderNumber;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "customer_name", nullable = false)
    private String customerName;

    /** wallet, original, replace. */
    @Column(name = "requested_resolution", nullable = false)
    private String requestedResolution;

    private String note;

    @Column(name = "order_delivered_at", nullable = false)
    private OffsetDateTime orderDeliveredAt;
}