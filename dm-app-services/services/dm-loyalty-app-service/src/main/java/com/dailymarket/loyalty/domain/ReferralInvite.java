package com.dailymarket.loyalty.domain;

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
import lombok.NoArgsConstructor;
import lombok.Setter;

/** referral_invites: status invited → joined → completed. */
@Entity
@Table(name = "referral_invites")
@Getter
@Setter
@NoArgsConstructor
public class ReferralInvite extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(name = "referral_code_id", nullable = false)
    private Long referralCodeId;

    @Column(name = "invitee_contact", columnDefinition = "citext", nullable = false)
    private String inviteeContact;

    @Column(name = "invitee_name")
    private String inviteeName;

    /** invited | joined | completed */
    @Column(name = "status", nullable = false)
    private String status = "invited";

    @Column(name = "referral_id")
    private Long referralId;

    public ReferralInvite(Long referralCodeId, String inviteeContact) {
        this.referralCodeId = referralCodeId;
        this.inviteeContact = inviteeContact;
    }

    @PrePersist
    void assignPublicId() {
        if (publicId == null) publicId = UUID.randomUUID();
    }
}
