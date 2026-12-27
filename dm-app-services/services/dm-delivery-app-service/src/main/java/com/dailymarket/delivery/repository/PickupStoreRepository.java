package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.PickupStore;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PickupStoreRepository extends JpaRepository<PickupStore, Long> {

    @Query(value = "SELECT * FROM pickup_stores WHERE code = CAST(:code AS citext)", nativeQuery = true)
    Optional<PickupStore> findByCode(String code);

    List<PickupStore> findByActiveTrueOrderByNameAsc();

    List<PickupStore> findAllByOrderByNameAsc();

    Optional<PickupStore> findByInventoryStoreId(Long inventoryStoreId);
}