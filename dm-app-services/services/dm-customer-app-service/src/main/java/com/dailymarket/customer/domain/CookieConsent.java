package com.dailymarket.customer.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** cookie_consents: exactly one of customer_id (logged in) or device_id (guest visitor cookie). */
@Entity
@Table(name = "cookie_consents")
@Getter
@Setter
@NoArgsConstructor
public class CookieConsent extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "device_id")
    private UUID deviceId;

    @Column(name = "allows_analytics", nullable = false)
    private boolean allowsAnalytics;

    @Column(name = "allows_marketing", nullable = false)
    private boolean allowsMarketing;

    @Column(name = "policy_version", nullable = false)
    private String policyVersion;
}
