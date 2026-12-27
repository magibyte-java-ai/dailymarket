package com.dailymarket.notification.config;

import java.time.Duration;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code dm.notification.*}. Providers are chosen per channel with {@code channels.<channel>.provider}
 * (env NOTIFY_PUSH_PROVIDER / NOTIFY_EMAIL_PROVIDER / NOTIFY_SMS_PROVIDER / NOTIFY_WHATSAPP_PROVIDER):
 * {@code log} (default) | {@code ses} (email) | {@code sns} (sms) | {@code fcm} (push) | {@code whatsapp} (whatsapp).
 * Credentials only come from the environment.
 */
@ConfigurationProperties(prefix = "dm.notification")
@Getter
@Setter
public class NotificationProperties {

    private Delivery delivery = new Delivery();
    private Aws aws = new Aws();
    private Ses ses = new Ses();
    private Sns sns = new Sns();
    private Fcm fcm = new Fcm();
    private Whatsapp whatsapp = new Whatsapp();

    /** After-commit delivery: in-process retries, then the sweeper retries queued/failed rows. */
    @Getter
    @Setter
    public static class Delivery {
        /** Attempts per delivery row in total (worker + sweeper). */
        private int maxAttempts = 4;
        /** First back-off between in-process retries (doubles each time). */
        private Duration backoff = Duration.ofSeconds(2);
        /** In-process attempts right after the commit (the rest are left to the sweeper). */
        private int immediateAttempts = 2;
        private Sweeper sweeper = new Sweeper();
        private int workerThreads = 4;
    }

    @Getter
    @Setter
    public static class Sweeper {
        private boolean enabled = true;
        private Duration interval = Duration.ofSeconds(60);
        /** A queued/failed row is retried when it has not changed for this long (the worker is done with it). */
        private Duration retryAfter = Duration.ofMinutes(2);
        /** Older rows are given up (left as failed). */
        private Duration maxAge = Duration.ofHours(24);
        private int batchSize = 50;
    }

    @Getter
    @Setter
    public static class Aws {
        /** AWS_REGION; credentials come from the default chain (env AWS_ACCESS_KEY_ID/AWS_SECRET_ACCESS_KEY, IRSA, instance role). */
        private String region = "ap-southeast-1";
        /** Optional endpoint override (LocalStack). */
        private String endpoint;
    }

    @Getter
    @Setter
    public static class Ses {
        /** SES_FROM_ADDRESS, a verified identity, e.g. "DailyMarket &lt;no-reply@dailymarket.com.my&gt;". */
        private String fromAddress;
        /** SES_CONFIGURATION_SET (optional): bounce/complaint events. */
        private String configurationSet;
    }

    @Getter
    @Setter
    public static class Sns {
        /** SNS_SMS_SENDER_ID (optional, where the destination country allows alphanumeric sender ids). */
        private String senderId;
        /** Transactional (OTP, order updates) or Promotional. */
        private String smsType = "Transactional";
    }

    @Getter
    @Setter
    public static class Fcm {
        /** FCM_PROJECT_ID (defaults to the service account's project_id). */
        private String projectId;
        /** FCM_CREDENTIALS_JSON: the service-account JSON itself (from a secret), or */
        private String credentialsJson;
        /** FCM_CREDENTIALS_FILE: a path to it. */
        private String credentialsFile;
        private String apiBase = "https://fcm.googleapis.com";
        /** NOTIFY_PUSH_TOKEN_KEY: base64 AES-256 key that device_tokens.token_encrypted is sealed with (AES-GCM). */
        private String tokenKey;
        private Duration connectTimeout = Duration.ofSeconds(3);
        private Duration readTimeout = Duration.ofSeconds(10);
    }

    @Getter
    @Setter
    public static class Whatsapp {
        /** WHATSAPP_TOKEN: system-user access token of the WhatsApp Business app. */
        private String token;
        /** WHATSAPP_PHONE_NUMBER_ID: the sending number's id in the Cloud API. */
        private String phoneNumberId;
        private String apiBase = "https://graph.facebook.com";
        private String apiVersion = "v21.0";
        private Duration connectTimeout = Duration.ofSeconds(3);
        private Duration readTimeout = Duration.ofSeconds(10);
    }
}
