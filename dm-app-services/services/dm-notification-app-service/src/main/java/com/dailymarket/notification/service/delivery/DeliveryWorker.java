package com.dailymarket.notification.service.delivery;

import com.dailymarket.notification.config.NotificationProperties;
import com.dailymarket.notification.repository.NotificationDeliveryRepository;
import com.dailymarket.notification.service.channel.ChannelSender;
import com.dailymarket.notification.service.channel.ChannelSender.OutboundMessage;
import com.dailymarket.notification.service.channel.ChannelSenders;
import com.dailymarket.notification.service.channel.DeliveryException;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Sends queued deliveries after the database transaction commits (so a rolled-back notification is never sent and
 * a slow provider never holds a transaction or a Kafka consumer), on the {@code notificationDeliveryExecutor} pool.
 *
 * <p>Each delivery is tried {@code immediate-attempts} times with exponential back-off; the row is then marked
 * {@code sent} or {@code failed} (attempts, last_error). Failed rows with attempts left are retried later by
 * {@link DeliverySweeper}; permanent provider errors (bad address, unregistered device) are not retried.
 */
@Component
public class DeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(DeliveryWorker.class);

    /** Sleeps between attempts; replaceable in tests. */
    interface Sleeper {
        void sleep(Duration d) throws InterruptedException;
    }

    private final ChannelSenders senders;
    private final NotificationDeliveryRepository deliveries;
    private final NotificationProperties.Delivery config;
    private final TaskExecutor executor;
    private final Sleeper sleeper;

    @org.springframework.beans.factory.annotation.Autowired
    public DeliveryWorker(ChannelSenders senders, NotificationDeliveryRepository deliveries, NotificationProperties props,
                          @Qualifier("notificationDeliveryExecutor") TaskExecutor executor) {
        this(senders, deliveries, props.getDelivery(), executor, d -> Thread.sleep(d.toMillis()));
    }

    DeliveryWorker(ChannelSenders senders, NotificationDeliveryRepository deliveries, NotificationProperties.Delivery config,
                   TaskExecutor executor, Sleeper sleeper) {
        this.senders = senders;
        this.deliveries = deliveries;
        this.config = config;
        this.executor = executor;
        this.sleeper = sleeper;
    }

    /** fallbackExecution: direct messages published outside a transaction are sent too. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onQueued(DeliveriesQueued event) {
        for (DeliveriesQueued.Job job : event.jobs()) {
            executor.execute(() -> deliver(job.deliveryId(), job.message(), 0, config.getImmediateAttempts()));
        }
    }

    /**
     * Tries one delivery up to {@code tries} times. {@code alreadyUsed} counts earlier attempts on the row.
     * @return true when sent
     */
    public boolean deliver(Long deliveryId, OutboundMessage m, int alreadyUsed, int tries) {
        ChannelSender sender = senders.forChannel(m.channel());
        int max = Math.min(tries, Math.max(1, config.getMaxAttempts() - alreadyUsed));
        Duration wait = config.getBackoff();
        for (int attempt = 1; ; attempt++) {
            try {
                String providerId = sender.send(m);
                if (deliveryId != null) deliveries.markSent(deliveryId, providerId);
                return true;
            } catch (RuntimeException ex) {
                boolean retryable = !(ex instanceof DeliveryException de) || de.isRetryable();
                String error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                if (!retryable || attempt >= max) {
                    log.warn("{} delivery {} to customer {} failed (attempt {}{}): {}", m.channel().dbValue(), deliveryId,
                            m.customerId(), alreadyUsed + attempt, retryable ? "" : ", permanent", error);
                    if (deliveryId != null) {
                        // a permanent error uses up every attempt so the sweeper leaves it alone
                        int used = retryable ? attempt : Math.max(attempt, config.getMaxAttempts() - alreadyUsed);
                        deliveries.markFailed(deliveryId, (short) used, truncate(error));
                    }
                    return false;
                }
                try {
                    sleeper.sleep(wait);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    if (deliveryId != null) deliveries.markFailed(deliveryId, (short) attempt, truncate(error));
                    return false;
                }
                wait = wait.multipliedBy(2);
            }
        }
    }

    static String truncate(String s) {
        return s.length() > 500 ? s.substring(0, 500) : s;
    }
}
