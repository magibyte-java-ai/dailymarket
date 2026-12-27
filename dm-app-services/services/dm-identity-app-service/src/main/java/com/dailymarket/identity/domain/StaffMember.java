package com.dailymarket.identity.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** A staff account (admin console). Staff tokens use sub = staff_members.id and roles ["ADMIN"]. */
@Entity
@Table(name = "staff_members")
@Getter
@Setter
public class StaffMember extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "email", nullable = false, columnDefinition = "citext")
    private String email;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", nullable = false)
    private Role role;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "mfa_secret_encrypted")
    private byte[] mfaSecretEncrypted;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(name = "invite_token_hash")
    private byte[] inviteTokenHash;

    @Column(name = "invited_at")
    private OffsetDateTime invitedAt;

    @Column(name = "last_login_at")
    private OffsetDateTime lastLoginAt;

    protected StaffMember() {}

    public StaffMember(String fullName, String email, Role role) {
        this.publicId = UUID.randomUUID();
        this.fullName = fullName;
        this.email = email;
        this.role = role;
        this.active = true;
    }

    /** Invited but the invite has not been accepted (no password yet). */
    public boolean isInvitePending() {
        return passwordHash == null && inviteTokenHash != null;
    }
}
