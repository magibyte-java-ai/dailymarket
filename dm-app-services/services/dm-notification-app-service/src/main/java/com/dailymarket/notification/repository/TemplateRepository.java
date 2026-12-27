package com.dailymarket.notification.repository;

import com.dailymarket.notification.domain.NotificationTemplate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TemplateRepository extends JpaRepository<NotificationTemplate, Long> {

    /** code is citext; the parameter is cast so the match is case-insensitive (a bound varchar compares as text). */
    @Query(value = "SELECT * FROM notification_templates WHERE code = CAST(:code AS citext)", nativeQuery = true)
    Optional<NotificationTemplate> findByCode(@Param("code") String code);
}
