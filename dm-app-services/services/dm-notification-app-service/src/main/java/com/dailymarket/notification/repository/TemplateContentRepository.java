package com.dailymarket.notification.repository;

import com.dailymarket.notification.domain.NotificationTemplateContent;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TemplateContentRepository extends JpaRepository<NotificationTemplateContent, Long> {

    List<NotificationTemplateContent> findByTemplateId(Long templateId);
}
