package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** order_documents: generated PDFs (receipt, packing slip, e-invoice) by storage key. */
@Entity
@Table(name = "order_documents")
@Getter
@Setter
@NoArgsConstructor
public class OrderDocument extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "document_type", nullable = false)
    private String documentType;            // receipt | packing_slip | einvoice

    @Column(name = "storage_key", nullable = false, unique = true)
    private String storageKey;
}
