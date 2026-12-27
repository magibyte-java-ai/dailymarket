package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** FPX banks and e-wallets offered at checkout (reference data, read-only for this service). */
@Entity
@Table(name = "payment_providers")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentProvider extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_method", nullable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "code", nullable = false, columnDefinition = "citext")
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "gateway_code")
    private String gatewayCode;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;
}
