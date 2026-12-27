package com.dailymarket.content.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.Setter;

/** Every published version is kept (PDPA consents record the accepted version); one current per page + language. */
@Entity
@Table(name = "page_versions")
@Getter
@Setter
public class PageVersion extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "page_id", nullable = false)
    private Long pageId;

    @Column(name = "language_code", nullable = false)
    private String languageCode = "en";

    @Column(name = "version_number", nullable = false)
    private int versionNumber;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String body;

    @Column(name = "is_current", nullable = false)
    private boolean current;

    @Column(name = "published_by_staff_id")
    private Long publishedByStaffId;

    /** Copy of the staff member's name (V3): staff live in dm_identity. */
    @Column(name = "published_by_name")
    private String publishedByName;

    @Column(name = "published_at", nullable = false)
    private OffsetDateTime publishedAt;
}