package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** einvoice_requests: LHDN MyInvois e-Invoice per order. TIN and ID number are encrypted (AES-GCM). */
@Entity
@Table(name = "einvoice_requests")
@Getter
@Setter
@NoArgsConstructor
public class EinvoiceRequest extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false, unique = true)
    private Long orderId;

    @Column(name = "buyer_name", nullable = false)
    private String buyerName;

    @Column(name = "tin_encrypted", nullable = false)
    private byte[] tinEncrypted;

    @Column(name = "id_number_encrypted", nullable = false)
    private byte[] idNumberEncrypted;

    @Column(name = "buyer_email", nullable = false, columnDefinition = "citext")
    private String buyerEmail;

    @Column(name = "billing_address", nullable = false)
    private String billingAddress;

    @Column(name = "status", nullable = false)
    private String status = "requested";    // requested | submitted | issued | rejected | cancelled

    @Column(name = "uin", unique = true)
    private String uin;

    @Column(name = "qr_url")
    private String qrUrl;

    @Column(name = "attempts", nullable = false)
    private short attempts;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "issued_at")
    private OffsetDateTime issuedAt;
}
