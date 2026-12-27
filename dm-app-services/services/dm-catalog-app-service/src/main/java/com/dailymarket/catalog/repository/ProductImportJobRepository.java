package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.ProductImportJob;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductImportJobRepository extends JpaRepository<ProductImportJob, Long> {
}
