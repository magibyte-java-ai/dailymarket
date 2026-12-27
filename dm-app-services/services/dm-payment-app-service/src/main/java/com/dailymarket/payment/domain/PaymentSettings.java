package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Single-row settings table (id = 1): cash-on-delivery limit and intent lifetime. */
@Entity
@Table(name = "payment_settings")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentSettings extends AuditedEntity {

    public static final short SINGLETON_ID = 1;

    @Id
    @Column(name = "id")
    private Short id;

    @Column(name = "is_cod_enabled", nullable = false)
    private boolean codEnabled;

    @Column(name = "cod_max_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal codMaxAmount;

    @Column(name = "intent_ttl_minutes", nullable = false)
    private int intentTtlMinutes;
}
