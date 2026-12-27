package com.dailymarket.platform.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.OffsetDateTime;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * Base for mutable tables: {@code created_at} and {@code updated_at} (timestamptz). The database trigger
 * {@code trg_set_updated_at} also maintains updated_at, so rows changed by plain SQL stay correct.
 * Append-only tables (ledgers, histories) extend {@link CreatedAtEntity} instead.
 */
@MappedSuperclass
public abstract class AuditedEntity extends CreatedAtEntity {

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
