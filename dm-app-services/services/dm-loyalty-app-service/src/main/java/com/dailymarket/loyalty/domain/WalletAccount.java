package com.dailymarket.loyalty.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "wallet_accounts")
@Getter
@NoArgsConstructor
public class WalletAccount extends AuditedEntity {

    @Id
    @Column(name = "customer_id")
    private Long customerId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", length = 3, nullable = false)
    private String currency;

    @Column(name = "is_frozen", nullable = false)
    private boolean frozen;
}
