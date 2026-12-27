package com.dailymarket.customer.repository;

import com.dailymarket.customer.domain.Consent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsentRepository extends JpaRepository<Consent, Long> {

    List<Consent> findByCustomerIdOrderByCreatedAtDesc(Long customerId);
}
