package com.dailymarket.customer.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** customer_notes: staff-only notes, never returned by customer APIs. */
@Entity
@Table(name = "customer_notes")
@Getter
@NoArgsConstructor
public class CustomerNote extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private Long customerId;

    @Column(name = "body", nullable = false)
    private String body;

    @Column(name = "staff_member_id", nullable = false)
    private Long staffMemberId;

    @Column(name = "staff_name", nullable = false)
    private String staffName;

    public CustomerNote(Long customerId, String body, Long staffMemberId, String staffName) {
        this.customerId = customerId;
        this.body = body;
        this.staffMemberId = staffMemberId;
        this.staffName = staffName;
    }
}
