package com.dailymarket.care.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** View claim_overviews: status (open/approved/rejected), claimed amount and counts. */
@Entity
@Immutable
@Table(name = "claim_overviews")
@Getter
@NoArgsConstructor
public class ClaimOverview {

    @Id
    private Long id;

    @Column(name = "claim_number", columnDefinition = "citext")
    private String claimNumber;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "order_number", columnDefinition = "citext")
    private String orderNumber;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "requested_resolution")
    private String requestedResolution;

    private String note;

    private String status;

    @Column(name = "claimed_amount")
    private BigDecimal claimedAmount;

    @Column(name = "item_count")
    private Long itemCount;

    @Column(name = "photo_count")
    private Long photoCount;

    @Column(name = "refund_amount")
    private BigDecimal refundAmount;

    @Column(name = "refund_destination")
    private String refundDestination;

    private String reply;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;
}