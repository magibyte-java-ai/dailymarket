package com.dailymarket.care.domain;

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

/** POST /contact → ticket "CS-20261123-0042". */
@Entity
@Table(name = "contact_tickets")
@Getter
@Setter
@NoArgsConstructor
public class ContactTicket extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ticket_number", nullable = false, columnDefinition = "citext")
    private String ticketNumber;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "sender_name", nullable = false)
    private String senderName;

    @Column(name = "sender_email", nullable = false, columnDefinition = "citext")
    private String senderEmail;

    @Column(nullable = false)
    private String message;

    @Column(nullable = false)
    private TicketStatus status = TicketStatus.NEW;

    @Column(name = "assigned_staff_id")
    private Long assignedStaffId;
}