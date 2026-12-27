package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.ProductOptionPrice;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ProductOptionPriceRepository extends JpaRepository<ProductOptionPrice, ProductOptionPrice.Key> {

    @Query("""
            select p from ProductOptionPrice p where p.productId in :productIds
             order by p.productId, p.groupSort, p.groupCode, p.choiceSort, p.choiceCode""")
    List<ProductOptionPrice> findForProducts(Collection<Long> productIds);
}
