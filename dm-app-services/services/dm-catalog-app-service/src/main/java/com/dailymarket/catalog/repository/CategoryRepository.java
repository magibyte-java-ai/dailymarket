package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.Category;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    Optional<Category> findBySlug(String slug);

    @Query("select c from Category c where lower(c.name) = lower(:name)")
    Optional<Category> findByNameInsensitive(String name);

    @Query("select distinct c from Category c left join fetch c.subcategories order by c.sortOrder, c.id")
    List<Category> findAllWithSubcategories();
}
