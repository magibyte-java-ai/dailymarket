package com.dailymarket.care.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Daily ticket counter; only incremented with the atomic upsert in TicketCounterRepository. */
@Entity
@Table(name = "ticket_counters")
@Getter
@NoArgsConstructor
public class TicketCounter extends AuditedEntity {

    @Id
    @Column(name = "ticket_date")
    private LocalDate ticketDate;

    @Column(name = "last_number", nullable = false)
    private Integer lastNumber;
}