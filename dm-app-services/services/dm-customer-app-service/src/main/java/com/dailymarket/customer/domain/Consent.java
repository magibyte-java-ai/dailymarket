package com.dailymarket.customer.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** consents: append-only PDPA history; the newest row per purpose wins. */
@Entity
@Table(name = "consents")
@Getter
@NoArgsConstructor
public class Consent extends CreatedAtEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    /** pdpa | marketing */
    @Column(name = "purpose", nullable = false)
    private String purpose;

    @Column(name = "is_granted", nullable = false)
    private boolean granted;

    @Column(name = "policy_version", nullable = false)
    private String policyVersion;

    /** signup | checkout | account */
    @Column(name = "source", nullable = false)
    private String source;

    public Consent(Long customerId, String purpose, boolean granted, String policyVersion, String source) {
        this.customerId = customerId;
        this.purpose = purpose;
        this.granted = granted;
        this.policyVersion = policyVersion;
        this.source = source;
    }
}
