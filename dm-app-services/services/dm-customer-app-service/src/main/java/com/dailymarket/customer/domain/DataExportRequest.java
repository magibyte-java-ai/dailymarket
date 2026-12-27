package com.dailymarket.customer.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** data_export_requests: PDPA access requests, produced asynchronously (queued → running → ready/failed → expired). */
@Entity
@Table(name = "data_export_requests")
@Getter
@Setter
@NoArgsConstructor
public class DataExportRequest extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private Long customerId;

    /** queued | running | ready | failed | expired */
    @Column(name = "status", nullable = false)
    private String status = "queued";

    @Column(name = "file_url")
    private String fileUrl;

    @Column(name = "expires_at")
    private OffsetDateTime expiresAt;

    @Column(name = "completed_at")
    private OffsetDateTime completedAt;

    public DataExportRequest(Long customerId) {
        this.customerId = customerId;
    }

    /** "ready" but past expires_at counts as expired. */
    public String effectiveStatus(OffsetDateTime now) {
        if ("ready".equals(status) && expiresAt != null && expiresAt.isBefore(now)) return "expired";
        return status;
    }
}
