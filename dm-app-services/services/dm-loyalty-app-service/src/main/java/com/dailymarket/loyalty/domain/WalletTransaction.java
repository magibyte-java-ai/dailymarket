package com.dailymarket.loyalty.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * wallet_transactions: append-only ledger. Read through JPA; rows are inserted by
 * {@link com.dailymarket.loyalty.repository.LedgerRepository} (ON CONFLICT on the reference makes every
 * event-driven entry idempotent, and the balance trigger refuses overdrafts and debits on frozen wallets).
 */
@Entity
@Immutable
@Table(name = "wallet_transactions")
@Getter
@NoArgsConstructor
public class WalletTransaction extends CreatedAtEntity {

    @Id
    private Long id;

    @Column(name = "public_id", nullable = false)
    private UUID publicId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "transaction_type", nullable = false)
    private WalletTxnType transactionType;

    @Column(name = "amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(name = "note", nullable = false)
    private String note;

    @Column(name = "reference_type", nullable = false)
    private String referenceType;

    @Column(name = "reference_id", nullable = false)
    private String referenceId;

    @Column(name = "staff_member_id")
    private Long staffMemberId;
}
