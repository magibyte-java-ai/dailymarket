package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.DeliveryMethod;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DeliveryMethodRepository extends JpaRepository<DeliveryMethod, Long> {

    @Query(value = "SELECT * FROM delivery_methods WHERE code = CAST(:code AS citext)", nativeQuery = true)
    Optional<DeliveryMethod> findByCode(String code);

    List<DeliveryMethod> findAllByOrderBySortOrderAsc();
}