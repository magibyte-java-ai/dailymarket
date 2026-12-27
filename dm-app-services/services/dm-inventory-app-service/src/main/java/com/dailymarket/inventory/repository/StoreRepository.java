package com.dailymarket.inventory.repository;

import com.dailymarket.inventory.domain.Store;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface StoreRepository extends JpaRepository<Store, Long> {

    @Query(value = "SELECT * FROM stores WHERE code = CAST(:code AS citext)", nativeQuery = true)
    Optional<Store> findByCode(String code);

    Optional<Store> findFirstByActiveTrueOrderByIdAsc();
}
