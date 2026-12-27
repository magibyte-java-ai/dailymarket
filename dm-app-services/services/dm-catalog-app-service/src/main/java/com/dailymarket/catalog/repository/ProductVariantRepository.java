package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.ProductVariant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {
    List<ProductVariant> findByProductIdInOrderByProductIdAscSortOrderAscIdAsc(Collection<Long> productIds);
}
