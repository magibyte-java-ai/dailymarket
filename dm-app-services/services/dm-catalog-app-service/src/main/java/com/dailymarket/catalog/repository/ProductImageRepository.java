package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.ProductImage;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProductImageRepository extends JpaRepository<ProductImage, Long> {

    @Query("""
            select i from ProductImage i join fetch i.mediaAsset left join fetch i.cutOptionChoice
             where i.product.id in :productIds order by i.product.id, i.position""")
    List<ProductImage> findForProducts(Collection<Long> productIds);
}
