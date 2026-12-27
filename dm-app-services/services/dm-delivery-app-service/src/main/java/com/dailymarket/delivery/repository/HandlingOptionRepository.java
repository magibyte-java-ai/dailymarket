package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.HandlingOption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HandlingOptionRepository extends JpaRepository<HandlingOption, Long> {

    List<HandlingOption> findAllByOrderBySortOrderAsc();
}