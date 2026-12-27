package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.ProductOptionChoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ProductOptionChoiceRepository extends JpaRepository<ProductOptionChoice, ProductOptionChoice.Key> {

    @Modifying(flushAutomatically = true)
    @Query("delete from ProductOptionChoice c where c.productId = :productId")
    int deleteByProduct(Long productId);

    long countByOptionChoiceId(Long optionChoiceId);
}
