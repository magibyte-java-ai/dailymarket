package com.dailymarket.notification.service.delivery;

import com.dailymarket.notification.service.channel.ChannelSender.OutboundMessage;
import java.util.List;

/**
 * Published inside the transaction that stored the notification; {@link DeliveryWorker} sends the messages only
 * after that transaction commits.
 *
 * @param jobs one per queued notification_deliveries row ({@code deliveryId} null for direct, unstored messages
 *             such as the sign-up OTP SMS)
 */
public record DeliveriesQueued(List<Job> jobs) {

    public record Job(Long deliveryId, OutboundMessage message) {}
}
