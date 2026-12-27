package com.dailymarket.care.repository;

import com.dailymarket.care.domain.ContactTicket;
import java.time.OffsetDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ContactTicketRepository extends JpaRepository<ContactTicket, Long> {

    @Query(value = "SELECT count(*) FROM contact_tickets WHERE sender_email = CAST(:email AS citext) AND created_at > :since", nativeQuery = true)
    long countRecent(String email, OffsetDateTime since);
}