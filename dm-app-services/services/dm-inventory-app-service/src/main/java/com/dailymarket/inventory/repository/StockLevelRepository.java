package com.dailymarket.inventory.repository;

import com.dailymarket.inventory.domain.StockLevel;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface StockLevelRepository extends JpaRepository<StockLevel, Long> {

    List<StockLevel> findByProductId(Long productId);

    List<StockLevel> findByProductIdIn(Collection<Long> productIds);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from StockLevel l where l.storeId = :storeId and l.productId = :productId and l.variantId = :variantId")
    Optional<StockLevel> lockItem(Long storeId, Long productId, Long variantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from StockLevel l where l.storeId = :storeId and l.productId = :productId and l.variantId is null")
    Optional<StockLevel> lockPool(Long storeId, Long productId);
}
