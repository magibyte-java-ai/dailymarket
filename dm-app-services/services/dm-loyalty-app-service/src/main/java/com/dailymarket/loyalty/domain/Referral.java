package com.dailymarket.loyalty.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** referrals: one per referred customer. The OWN_CODE trigger refuses self-referrals. */
@Entity
@Table(name = "referrals")
@Getter
@Setter
@NoArgsConstructor
public class Referral extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "referral_code_id", nullable = false)
    private Long referralCodeId;

    @Column(name = "referee_customer_id", nullable = false)
    private Long refereeCustomerId;

    @Column(name = "status", nullable = false)
    private ReferralStatus status = ReferralStatus.JOINED;

    @Column(name = "qualifying_order_id")
    private Long qualifyingOrderId;

    @Column(name = "reward_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal rewardAmount;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    public Referral(Long referralCodeId, Long refereeCustomerId, BigDecimal rewardAmount) {
        this.referralCodeId = referralCodeId;
        this.refereeCustomerId = refereeCustomerId;
        this.rewardAmount = rewardAmount;
    }
}
