package com.dailymarket.customer.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** customer_profiles: id = dm_identity users.id (assigned, never generated). */
@Entity
@Table(name = "customer_profiles")
@Getter
@Setter
@NoArgsConstructor
public class CustomerProfile extends AuditedEntity {

    @Id
    private Long id;

    @Column(name = "full_name")
    private String fullName;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "preferred_language", nullable = false)
    private String preferredLanguage = "en";

    @Column(name = "location_name")
    private String locationName;

    @Column(name = "location_area")
    private String locationArea;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "location_postcode", length = 5)
    private String locationPostcode;

    @Column(name = "substitution_preference", nullable = false)
    private SubstitutionPreference substitutionPreference = SubstitutionPreference.SIMILAR;

    @Column(name = "is_blocked", nullable = false)
    private boolean blocked;

    @Column(name = "blocked_reason")
    private String blockedReason;

    @Column(name = "deletion_reason")
    private String deletionReason;

    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;

    public CustomerProfile(Long id) {
        this.id = id;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** active | blocked | deleted (the status other services and the admin table see). */
    public String status() {
        if (isDeleted()) return "deleted";
        return blocked ? "blocked" : "active";
    }
}
