package com.dailymarket.notification.service.delivery;

import com.dailymarket.notification.client.CustomerClient;
import com.dailymarket.notification.client.CustomerClient.CustomerContact;
import com.dailymarket.notification.config.NotificationProperties;
import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.domain.DeviceToken;
import com.dailymarket.notification.domain.Notification;
import com.dailymarket.notification.repository.DeviceTokenRepository;
import com.dailymarket.notification.repository.NotificationDeliveryRepository;
import com.dailymarket.notification.repository.NotificationRepository;
import com.dailymarket.notification.service.channel.ChannelSender.OutboundMessage;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Retries {@code queued} / {@code failed} notification_deliveries that still have attempts left (the worker gave up
 * for now, or the process stopped before sending). Rows are claimed with {@code FOR UPDATE SKIP LOCKED} and their
 * updated_at bumped, so several replicas never send the same row at the same time. The retry sends the stored
 * notification's title and body (the channel-specific template text is not kept).
 */
@Component
@ConditionalOnProperty(name = "dm.notification.delivery.sweeper.enabled", havingValue = "true", matchIfMissing = true)
public class DeliverySweeper {

    private static final Logger log = LoggerFactory.getLogger(DeliverySweeper.class);

    static final String CLAIM = """
            WITH due AS (
                SELECT d.id, d.created_at
                  FROM notification_deliveries d
                 WHERE d.status IN ('queued', 'failed')
                   AND d.attempts < ?
                   AND d.created_at > now() - make_interval(secs => ?)
                   AND d.updated_at < now() - make_interval(secs => ?)
                 ORDER BY d.created_at
                 LIMIT ?
                   FOR UPDATE SKIP LOCKED)
            UPDATE notification_deliveries t
               SET updated_at = now()
              FROM due
             WHERE t.id = due.id AND t.created_at = due.created_at
            RETURNING t.id, t.notification_id, t.channel, t.attempts""";

    record Claimed(long id, long notificationId, Channel channel, int attempts) {}

    private final JdbcTemplate jdbc;
    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;
    private final DeviceTokenRepository devices;
    private final CustomerClient customers;
    private final DeliveryWorker worker;
    private final NotificationProperties.Delivery config;

    public DeliverySweeper(JdbcTemplate jdbc, NotificationRepository notifications, NotificationDeliveryRepository deliveries,
                           DeviceTokenRepository devices, CustomerClient customers, DeliveryWorker worker, NotificationProperties props) {
        this.jdbc = jdbc;
        this.notifications = notifications;
        this.deliveries = deliveries;
        this.devices = devices;
        this.customers = customers;
        this.worker = worker;
        this.config = props.getDelivery();
    }

    @Scheduled(initialDelayString = "${dm.notification.delivery.sweeper.interval:60s}",
               fixedDelayString = "${dm.notification.delivery.sweeper.interval:60s}")
    public void sweep() {
        try {
            int n = retryDue();
            if (n > 0) log.info("Retried {} queued/failed deliveries", n);
        } catch (RuntimeException e) {
            log.warn("Delivery sweep failed: {}", e.getMessage());
        }
    }

    /** @return how many rows were retried */
    public int retryDue() {
        NotificationProperties.Sweeper s = config.getSweeper();
        List<Claimed> due = jdbc.query(CLAIM, (rs, i) -> new Claimed(rs.getLong("id"), rs.getLong("notification_id"),
                        Channel.of(rs.getString("channel")), rs.getInt("attempts")),
                config.getMaxAttempts(), s.getMaxAge().toSeconds(), s.getRetryAfter().toSeconds(), s.getBatchSize());
        for (Claimed c : due) retry(c);
        return due.size();
    }

    void retry(Claimed c) {
        Optional<Notification> n = notifications.findById(c.notificationId());
        if (n.isEmpty()) return;   // erased (PDPA) meanwhile; the row cascades away
        Notification note = n.get();
        String to = null;
        List<Long> deviceIds = null;
        if (c.channel() == Channel.PUSH) {
            deviceIds = devices.findByCustomerId(note.getCustomerId()).stream().map(DeviceToken::getId).toList();
        } else {
            Optional<CustomerContact> contact = customers.contact(note.getCustomerId());
            to = contact.map(x -> c.channel() == Channel.EMAIL ? x.email() : x.phone()).orElse(null);
        }
        if (c.channel() == Channel.PUSH ? deviceIds.isEmpty() : (to == null || to.isBlank())) {
            deliveries.markFailed(c.id(), (short) Math.max(1, config.getMaxAttempts() - c.attempts()),
                    c.channel() == Channel.PUSH ? "NO_DEVICE" : "NO_ADDRESS");
            return;
        }
        OutboundMessage m = new OutboundMessage(note.getCustomerId(), c.channel(), to, deviceIds, null,
                note.getTitle(), note.getBody(), null, note.getLinkUrl());
        worker.deliver(c.id(), m, c.attempts(), 1);
    }
}
