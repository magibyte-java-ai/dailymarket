package com.dailymarket.care.repository;

import com.dailymarket.care.domain.TicketCounter;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TicketCounterRepository extends JpaRepository<TicketCounter, LocalDate> {

    /** Race-free daily number: one atomic upsert, the row lock serialises concurrent senders. */
    @Query(value = """
            INSERT INTO ticket_counters (ticket_date, last_number) VALUES (:day, 1)
            ON CONFLICT (ticket_date) DO UPDATE SET last_number = ticket_counters.last_number + 1
            RETURNING last_number
            """, nativeQuery = true)
    int next(LocalDate day);
}