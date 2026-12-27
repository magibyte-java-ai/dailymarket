package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.ProductOptionGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ProductOptionGroupRepository extends JpaRepository<ProductOptionGroup, ProductOptionGroup.Key> {

    /** Cascades to product_option_choices in the database. */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("delete from ProductOptionGroup g where g.productId = :productId")
    int deleteByProduct(Long productId);

    long countByOptionGroupId(Long optionGroupId);
}
