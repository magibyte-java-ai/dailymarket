package com.dailymarket.notification.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

/**
 * One channel attempt (notification_deliveries, partitioned by month; PK (id, created_at), mapped by id).
 * API ids are "msg_<id>".
 */
@Entity
@Table(name = "notification_deliveries")
@Getter
public class NotificationDelivery extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "notification_id", nullable = false)
    private Long notificationId;

    @Column(name = "channel", nullable = false)
    private Channel channel;

    @Column(name = "provider", nullable = false)
    private String provider;

    @Column(name = "provider_message_id")
    private String providerMessageId;

    @Column(name = "status", nullable = false)
    private DeliveryStatus status;

    @Column(name = "attempts", nullable = false)
    private Short attempts;

    @Column(name = "last_error")
    private String lastError;

    protected NotificationDelivery() {}

    public NotificationDelivery(Long notificationId, Channel channel, String provider) {
        this.notificationId = notificationId;
        this.channel = channel;
        this.provider = provider;
        this.status = DeliveryStatus.QUEUED;
        this.attempts = 0;
    }

    public void sent(String providerMessageId) {
        this.status = DeliveryStatus.SENT;
        this.providerMessageId = providerMessageId;
        this.attempts = (short) (attempts + 1);
        this.lastError = null;
    }

    public void failed(String error) {
        this.status = DeliveryStatus.FAILED;
        this.attempts = (short) (attempts + 1);
        this.lastError = error == null ? null : error.substring(0, Math.min(error.length(), 500));
    }

    public void suppressed(String reason) {
        this.status = DeliveryStatus.SUPPRESSED;
        this.lastError = reason;
    }

    public String apiId() {
        return "msg_" + id;
    }
}
