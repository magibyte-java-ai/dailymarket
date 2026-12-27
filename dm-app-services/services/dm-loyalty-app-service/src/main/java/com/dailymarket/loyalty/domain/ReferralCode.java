package com.dailymarket.loyalty.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** referral_codes: one per customer (the referrer). Inserted by LedgerRepository#ensureReferralCode. */
@Entity
@Table(name = "referral_codes")
@Getter
@NoArgsConstructor
public class ReferralCode extends AuditedEntity {

    @Id
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "code", columnDefinition = "citext", nullable = false)
    private String code;
}
