package com.dailymarket.notification.service.channel;

import com.dailymarket.notification.domain.Channel;
import java.util.List;

/**
 * Sends one rendered message on one channel. Implementations are selected per channel by
 * {@code dm.notification.channels.<channel>.provider} (env NOTIFY_<CHANNEL>_PROVIDER), see ChannelProviderConfiguration:
 * log (default, LoggingChannelSender); email ses (Amazon SES v2); sms sns (Amazon SNS);
 * push fcm (Firebase Cloud Messaging HTTP v1); whatsapp whatsapp (Meta WhatsApp Cloud API).
 * Senders are called after the transaction commits (DeliveryWorker). Throw {@link DeliveryException} to say whether
 * a failure is worth retrying.
 */public interface ChannelSender {

    Channel channel();

    /** Provider name stored in notification_deliveries.provider ("log", "FCM", "SES"…). */
    String provider();

    /** @return the provider's message id. Throw to record a failed attempt. */
    String send(OutboundMessage message);

    /**
     * @param to              e-mail address or phone number; null for push
     * @param deviceTokenIds  device_tokens ids for push (the sender decrypts the token)
     */
    record OutboundMessage(Long customerId, Channel channel, String to, List<Long> deviceTokenIds, String language,
                           String subject, String body, String providerTemplate, String link) {}
}
