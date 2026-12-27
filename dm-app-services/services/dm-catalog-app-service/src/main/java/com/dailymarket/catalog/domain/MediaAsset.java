package com.dailymarket.catalog.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** Uploaded image metadata (POST /admin/media). The bytes live in {@code MediaStorage} (local disk / S3). */
@Entity
@Table(name = "media_assets")
@Getter
@Setter
public class MediaAsset extends AuditedEntity {

    public static final String API_PREFIX = "med_";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    /** product | banner | category */
    @Column(nullable = false)
    private String purpose;

    @Column(name = "storage_key", nullable = false)
    private String storageKey;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "width_px", nullable = false)
    private int widthPx;

    @Column(name = "height_px", nullable = false)
    private int heightPx;

    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    @Column(name = "uploaded_by_staff_id")
    private Long uploadedByStaffId;

    @PrePersist
    void assignPublicId() {
        if (publicId == null) publicId = UUID.randomUUID();
    }

    public String apiId() {
        return API_PREFIX + publicId;
    }
}
