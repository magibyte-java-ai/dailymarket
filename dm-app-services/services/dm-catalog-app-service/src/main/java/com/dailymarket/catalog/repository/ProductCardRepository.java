package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.ProductCard;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ProductCardRepository extends JpaRepository<ProductCard, Long>, JpaSpecificationExecutor<ProductCard> {
}
