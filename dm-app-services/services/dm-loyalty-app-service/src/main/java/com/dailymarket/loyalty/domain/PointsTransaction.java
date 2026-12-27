package com.dailymarket.loyalty.domain;

import com.dailymarket.platform.persistence.jpa.CreatedAtEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** points_transactions: append-only ledger (pending and available buckets). Inserted by LedgerRepository. */
@Entity
@Immutable
@Table(name = "points_transactions")
@Getter
@NoArgsConstructor
public class PointsTransaction extends CreatedAtEntity {

    public static final String PENDING = "pending";
    public static final String AVAILABLE = "available";

    @Id
    private Long id;

    @Column(name = "public_id", nullable = false)
    private UUID publicId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "transaction_type", nullable = false)
    private PointsTxnType transactionType;

    /** pending | available */
    @Column(name = "balance_bucket", nullable = false)
    private String balanceBucket;

    @Column(name = "points", nullable = false)
    private Integer points;

    @Column(name = "note", nullable = false)
    private String note;

    @Column(name = "reference_type", nullable = false)
    private String referenceType;

    @Column(name = "reference_id", nullable = false)
    private String referenceId;

    @Column(name = "expires_on")
    private LocalDate expiresOn;
}
