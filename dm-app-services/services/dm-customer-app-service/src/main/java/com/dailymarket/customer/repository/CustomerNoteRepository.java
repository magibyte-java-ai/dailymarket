package com.dailymarket.customer.repository;

import com.dailymarket.customer.domain.CustomerNote;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerNoteRepository extends JpaRepository<CustomerNote, Long> {

    /** Newest first: the order the admin UI shows, and what DELETE …/notes/:index counts in. */
    List<CustomerNote> findByCustomerIdOrderByCreatedAtDescIdDesc(Long customerId);
}
