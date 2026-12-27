package com.dailymarket.identity.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;

/** A rotating refresh token, stored as sha256(token). Owned by a user or a staff member (exactly one). */
@Entity
@Table(name = "refresh_tokens")
@Getter
public class RefreshToken extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "staff_member_id")
    private Long staffMemberId;

    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "token_hash", nullable = false)
    private byte[] tokenHash;

    @Column(name = "user_agent")
    private String userAgent;

    @Column(name = "expires_at", nullable = false)
    private OffsetDateTime expiresAt;

    @Column(name = "revoked_at")
    private OffsetDateTime revokedAt;

    protected RefreshToken() {}

    public RefreshToken(Long userId, Long staffMemberId, UUID familyId, byte[] tokenHash, String userAgent, OffsetDateTime expiresAt) {
        this.userId = userId;
        this.staffMemberId = staffMemberId;
        this.familyId = familyId;
        this.tokenHash = tokenHash;
        this.userAgent = userAgent == null ? null : userAgent.substring(0, Math.min(userAgent.length(), 300));
        this.expiresAt = expiresAt;
    }

    public void revoke(OffsetDateTime at) {
        if (revokedAt == null) revokedAt = at;
    }

    public boolean isStaff() {
        return staffMemberId != null;
    }
}
