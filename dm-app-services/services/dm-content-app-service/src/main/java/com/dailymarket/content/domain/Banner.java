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

/** Home page banner. API id is the slug. */
@Entity
@Table(name = "banners")
@Getter
@Setter
public class Banner extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, columnDefinition = "citext")
    private String slug;

    @Column(nullable = false)
    private String title;

    @Column(name = "body_text")
    private String bodyText;

    @Column(name = "cta_label")
    private String ctaLabel;

    @Column(name = "link_url", nullable = false)
    private String linkUrl;

    /** teal | orange | sky | rose | amber | emerald | slate */
    @Column(nullable = false)
    private String theme = "teal";

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "starts_at")
    private OffsetDateTime startsAt;

    @Column(name = "ends_at")
    private OffsetDateTime endsAt;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    /** Active, started and not yet ended at {@code now}. */
    public boolean isLive(OffsetDateTime now) {
        return active && (startsAt == null || !startsAt.isAfter(now)) && (endsAt == null || endsAt.isAfter(now));
    }
}