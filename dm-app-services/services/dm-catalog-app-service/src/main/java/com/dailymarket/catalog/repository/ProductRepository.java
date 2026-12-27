package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.Product;
import com.dailymarket.catalog.domain.ProductStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findBySlug(String slug);

    boolean existsBySlug(String slug);

    long countByCategoryId(Long categoryId);

    long countBySubcategoryId(Long subcategoryId);

    @Query("""
            select p from Product p join fetch p.category join fetch p.subcategory join fetch p.vendor
             where p.id in :ids""")
    List<Product> findAllWithRefs(Collection<Long> ids);

    @Query("""
            select p.id from Product p where p.slug in :slugs""")
    List<Long> findIdsBySlugs(Collection<String> slugs);

    @Query("select p.id, t.name from Product p join p.tags t where p.id in :ids order by t.name")
    List<Object[]> findTagNames(Collection<Long> ids);

    @Query("select p.subcategory.id, count(p) from Product p group by p.subcategory.id")
    List<Object[]> countAllBySubcategory();

    @Query("select p.subcategory.id, count(p) from Product p where p.status = :status group by p.subcategory.id")
    List<Object[]> countBySubcategory(ProductStatus status);
}
