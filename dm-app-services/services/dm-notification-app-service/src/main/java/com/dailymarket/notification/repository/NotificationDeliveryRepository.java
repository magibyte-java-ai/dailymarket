package com.dailymarket.notification.repository;

import com.dailymarket.notification.domain.NotificationDelivery;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, Long> {

    List<NotificationDelivery> findByNotificationIdIn(Collection<Long> notificationIds);

    /** After a provider accepted the message (one attempt more). */
    @Transactional
    @Modifying
    @Query(value = """
            UPDATE notification_deliveries
               SET status = 'sent', provider_message_id = :providerMessageId, attempts = attempts + 1, last_error = NULL
             WHERE id = :id""", nativeQuery = true)
    int markSent(@Param("id") Long id, @Param("providerMessageId") String providerMessageId);

    /** After {@code tries} failed attempts. */
    @Transactional
    @Modifying
    @Query(value = """
            UPDATE notification_deliveries
               SET status = 'failed', attempts = LEAST(32000, attempts + :tries), last_error = :error
             WHERE id = :id""", nativeQuery = true)
    int markFailed(@Param("id") Long id, @Param("tries") short tries, @Param("error") String error);
}
