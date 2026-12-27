package com.dailymarket.identity.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.Set;
import lombok.Getter;

/** A linked identity-provider account. provider CHECK (V4) allows google, github, facebook, apple. */
@Entity
@Table(name = "user_social_logins")
@Getter
public class UserSocialLogin extends AuditedEntity {

    /** Providers the schema can store (user_social_logins.provider CHECK). */
    public static final Set<String> STORABLE_PROVIDERS = Set.of("google", "github", "facebook", "apple");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "provider", nullable = false)
    private String provider;

    @Column(name = "provider_subject", nullable = false)
    private String providerSubject;

    protected UserSocialLogin() {}

    public UserSocialLogin(Long userId, String provider, String providerSubject) {
        this.userId = userId;
        this.provider = provider;
        this.providerSubject = providerSubject;
    }
}
