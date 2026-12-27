package com.dailymarket.loyalty.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.Getter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** View wallet_balances. */
@Entity
@Immutable
@Table(name = "wallet_balances")
@Getter
public class WalletBalance {

    @Id
    @Column(name = "customer_id")
    private Long customerId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", length = 3)
    private String currency;

    @Column(name = "balance", precision = 12, scale = 2)
    private BigDecimal balance;

    @Column(name = "last_activity_at")
    private OffsetDateTime lastActivityAt;
}
