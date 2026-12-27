package com.dailymarket.customer.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** einvoice_profiles: LHDN MyInvois buyer; TIN and ID numbers are encrypted by the app (AES-GCM). */
@Entity
@Table(name = "einvoice_profiles")
@Getter
@Setter
@NoArgsConstructor
public class EinvoiceProfile extends AuditedEntity {

    @Id
    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "buyer_name", nullable = false)
    private String buyerName;

    @Column(name = "tin_encrypted", nullable = false)
    private byte[] tinEncrypted;

    @Column(name = "id_number_encrypted", nullable = false)
    private byte[] idNumberEncrypted;

    @Column(name = "email", columnDefinition = "citext", nullable = false)
    private String email;

    @Column(name = "billing_address", nullable = false)
    private String billingAddress;

    public EinvoiceProfile(Long customerId) {
        this.customerId = customerId;
    }
}
