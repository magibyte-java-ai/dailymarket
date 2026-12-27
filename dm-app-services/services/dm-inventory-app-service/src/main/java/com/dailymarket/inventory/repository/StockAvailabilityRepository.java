package com.dailymarket.inventory.repository;

import com.dailymarket.inventory.domain.StockAvailability;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockAvailabilityRepository extends JpaRepository<StockAvailability, Long> {

    List<StockAvailability> findByProductIdIn(Collection<Long> productIds);
}
