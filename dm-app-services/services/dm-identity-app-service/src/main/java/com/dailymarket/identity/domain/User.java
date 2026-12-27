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
import lombok.Setter;

/** A shopper login account (users). users.id is also the customer id everywhere else. */
@Entity
@Table(name = "users")
@Getter
@Setter
public class User extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(name = "email", columnDefinition = "citext")
    private String email;

    @Column(name = "phone")
    private String phone;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "status", nullable = false)
    private UserStatus status;

    @Column(name = "last_login_at")
    private OffsetDateTime lastLoginAt;

    protected User() {}

    public static User withEmail(String email) {
        User u = new User();
        u.publicId = UUID.randomUUID();
        u.email = email;
        u.status = UserStatus.ACTIVE;
        return u;
    }

    public static User withPhone(String phone) {
        User u = new User();
        u.publicId = UUID.randomUUID();
        u.phone = phone;
        u.status = UserStatus.ACTIVE;
        return u;
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    /** PDPA erasure: users.chk_users_login_method needs an e-mail or phone, so a non-personal placeholder is kept. */
    public void anonymise() {
        this.email = "deleted+" + publicId + "@deleted.invalid";
        this.phone = null;
        this.passwordHash = null;
        this.status = UserStatus.DELETED;
    }
}
