package com.dailymarket.notification.repository;

import com.dailymarket.notification.domain.DeviceToken;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

    List<DeviceToken> findByCustomerId(Long customerId);

    @Modifying
    @Query(value = "DELETE FROM device_tokens WHERE customer_id = :customerId", nativeQuery = true)
    int deleteAllForCustomer(@Param("customerId") Long customerId);
}
