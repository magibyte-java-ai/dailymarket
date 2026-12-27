package com.dailymarket.customer.repository;

import com.dailymarket.customer.domain.EinvoiceProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EinvoiceProfileRepository extends JpaRepository<EinvoiceProfile, Long> {
}
