package com.dailymarket.notification.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A bell item. The customer sees it in-app; deliveries on other channels are in notification_deliveries. */
@Entity
@Table(name = "notifications")
@Getter
@Setter
public class Notification extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "notification_type", nullable = false)
    private NotificationType type;

    @Column(name = "template_id")
    private Long templateId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "body", nullable = false)
    private String body;

    @Column(name = "link_url")
    private String linkUrl;

    @Column(name = "order_number", columnDefinition = "citext")
    private String orderNumber;

    @Column(name = "source_event_id")
    private UUID sourceEventId;

    @Column(name = "read_at")
    private OffsetDateTime readAt;

    protected Notification() {}

    public Notification(Long customerId, NotificationType type, Long templateId, String title, String body,
                        String linkUrl, String orderNumber, UUID sourceEventId) {
        this.publicId = UUID.randomUUID();
        this.customerId = customerId;
        this.type = type;
        this.templateId = templateId;
        this.title = title;
        this.body = body;
        this.linkUrl = linkUrl;
        this.orderNumber = orderNumber;
        this.sourceEventId = sourceEventId;
    }

    @PrePersist
    void prePersist() {
        if (publicId == null) publicId = UUID.randomUUID();
    }

    public boolean isRead() {
        return readAt != null;
    }
}
