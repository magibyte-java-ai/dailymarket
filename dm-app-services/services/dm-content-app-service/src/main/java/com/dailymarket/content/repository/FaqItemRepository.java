package com.dailymarket.content.repository;

import com.dailymarket.content.domain.FaqItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FaqItemRepository extends JpaRepository<FaqItem, Long> {
    List<FaqItem> findAllByOrderBySortOrderAscIdAsc();

    List<FaqItem> findByActiveTrueOrderBySortOrderAscIdAsc();
}