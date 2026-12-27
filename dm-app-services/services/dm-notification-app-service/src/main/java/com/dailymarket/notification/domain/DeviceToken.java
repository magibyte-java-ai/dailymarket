package com.dailymarket.notification.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;

/** A push token (encrypted by the app with KMS before it is stored). */
@Entity
@Table(name = "device_tokens")
@Getter
public class DeviceToken extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "platform", nullable = false)
    private String platform;

    @Column(name = "token_hash", nullable = false)
    private byte[] tokenHash;

    @Column(name = "token_encrypted", nullable = false)
    private byte[] tokenEncrypted;

    @Column(name = "last_seen_at", nullable = false)
    private OffsetDateTime lastSeenAt;

    protected DeviceToken() {}
}
