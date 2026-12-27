package com.dailymarket.customer.repository;

import com.dailymarket.customer.domain.ConsentState;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsentStateRepository extends JpaRepository<ConsentState, Long> {
}
