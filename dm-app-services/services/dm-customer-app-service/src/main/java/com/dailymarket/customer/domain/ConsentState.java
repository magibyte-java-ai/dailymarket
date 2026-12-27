package com.dailymarket.customer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

/** View customer_consent_states: the latest PDPA and marketing choice per customer. */
@Entity
@Immutable
@Table(name = "customer_consent_states")
@Getter
public class ConsentState {

    @Id
    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "pdpa_granted")
    private Boolean pdpaGranted;

    @Column(name = "marketing_granted")
    private Boolean marketingGranted;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;
}
