package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.Subcategory;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubcategoryRepository extends JpaRepository<Subcategory, Long> {
    Optional<Subcategory> findByCategoryIdAndSlug(Long categoryId, String slug);
}
