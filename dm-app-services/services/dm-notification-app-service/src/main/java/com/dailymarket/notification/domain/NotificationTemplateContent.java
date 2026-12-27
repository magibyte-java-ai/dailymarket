package com.dailymarket.notification.domain;

import com.dailymarket.platform.persistence.jpa.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;

/** Template text per channel (in_app, push, email, sms, whatsapp) and language (en, zh, ms), with {{placeholders}}. */
@Entity
@Table(name = "notification_template_contents")
@Getter
public class NotificationTemplateContent extends AuditedEntity {

    public static final String IN_APP = "in_app";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "template_id", nullable = false)
    private Long templateId;

    @Column(name = "channel", nullable = false)
    private String channel;

    @Column(name = "language_code", nullable = false)
    private String languageCode;

    @Column(name = "subject")
    private String subject;

    @Column(name = "body", nullable = false)
    private String body;

    @Column(name = "provider_template")
    private String providerTemplate;

    protected NotificationTemplateContent() {}

    /** For tests and previews. */
    public NotificationTemplateContent(Long templateId, String channel, String languageCode, String subject, String body) {
        this.templateId = templateId;
        this.channel = channel;
        this.languageCode = languageCode;
        this.subject = subject;
        this.body = body;
    }
}
