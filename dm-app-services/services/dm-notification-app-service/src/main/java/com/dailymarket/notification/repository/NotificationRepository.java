package com.dailymarket.notification.repository;

import com.dailymarket.notification.domain.Notification;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Page<Notification> findByCustomerId(Long customerId, Pageable pageable);

    Page<Notification> findByCustomerIdAndReadAtIsNull(Long customerId, Pageable pageable);

    long countByCustomerIdAndReadAtIsNull(Long customerId);

    boolean existsByCustomerIdAndSourceEventId(Long customerId, UUID sourceEventId);

    @Modifying
    @Query("update Notification n set n.readAt = :at where n.customerId = :customerId and n.readAt is null and n.publicId in :ids")
    int markRead(@Param("customerId") Long customerId, @Param("ids") Collection<UUID> ids, @Param("at") OffsetDateTime at);

    @Modifying
    @Query("update Notification n set n.readAt = :at where n.customerId = :customerId and n.readAt is null")
    int markAllRead(@Param("customerId") Long customerId, @Param("at") OffsetDateTime at);

    /** PDPA erasure: deliveries go with them (ON DELETE CASCADE). */
    @Modifying
    @Query(value = "DELETE FROM notifications WHERE customer_id = :customerId", nativeQuery = true)
    int deleteAllForCustomer(@Param("customerId") Long customerId);
}
