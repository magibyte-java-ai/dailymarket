package com.dailymarket.care.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * The decision on a claim. chk_claim_resolutions_refund: approved ⇒ refund_amount &gt; 0 and a destination
 * (wallet/original); rejected ⇒ 0 and none.
 */
@Entity
@Table(name = "claim_resolutions")
@Getter
@Setter
@NoArgsConstructor
public class ClaimResolution extends AuditedEntity {

    @Id
    @Column(name = "claim_id")
    private Long claimId;

    /** approved or rejected. */
    @Column(nullable = false)
    private String decision;

    @Column(name = "refund_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal refundAmount = BigDecimal.ZERO;

    /** wallet or original (null when rejected). */
    @Column(name = "refund_destination")
    private String refundDestination;

    @Column(nullable = false)
    private String reply;

    @Column(name = "resolved_by_staff_id", nullable = false)
    private Long resolvedByStaffId;
}