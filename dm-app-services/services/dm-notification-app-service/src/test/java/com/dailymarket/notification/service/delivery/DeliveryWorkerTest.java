package com.dailymarket.notification.service.delivery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.notification.config.NotificationProperties;
import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.repository.NotificationDeliveryRepository;
import com.dailymarket.notification.service.channel.ChannelSender;
import com.dailymarket.notification.service.channel.ChannelSender.OutboundMessage;
import com.dailymarket.notification.service.channel.ChannelSenders;
import com.dailymarket.notification.service.channel.DeliveryException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/** After-commit delivery: retries with back-off, status updates, permanent errors. */
class DeliveryWorkerTest {

    ChannelSender email = mock(ChannelSender.class);
    NotificationDeliveryRepository deliveries = mock(NotificationDeliveryRepository.class);
    NotificationProperties.Delivery config = new NotificationProperties.Delivery();
    List<Duration> sleeps = new ArrayList<>();
    DeliveryWorker worker;
    OutboundMessage msg = new OutboundMessage(1L, Channel.EMAIL, "john@example.com", null, "en", "Hi", "Body", null, null);

    @BeforeEach
    void setUp() {
        when(email.channel()).thenReturn(Channel.EMAIL);
        when(email.provider()).thenReturn("SES");
        ChannelSenders senders = new ChannelSenders(List.of(email), new MockEnvironment());
        config.setImmediateAttempts(3);
        config.setMaxAttempts(4);
        config.setBackoff(Duration.ofSeconds(1));
        worker = new DeliveryWorker(senders, deliveries, config, Runnable::run, sleeps::add);
    }

    @Test
    void queuedEventSendsAndMarksSent() {
        when(email.send(msg)).thenReturn("ses-1");
        worker.onQueued(new DeliveriesQueued(List.of(new DeliveriesQueued.Job(10L, msg))));
        verify(deliveries).markSent(10L, "ses-1");
        assertThat(sleeps).isEmpty();
    }

    @Test
    void temporaryFailuresAreRetriedWithBackoff() {
        when(email.send(msg)).thenThrow(DeliveryException.temporary("throttled", null)).thenReturn("ses-2");
        assertThat(worker.deliver(10L, msg, 0, 3)).isTrue();
        verify(deliveries).markSent(10L, "ses-2");
        assertThat(sleeps).containsExactly(Duration.ofSeconds(1));
    }

    @Test
    void givesUpAfterImmediateAttemptsAndRecordsThem() {
        when(email.send(msg)).thenThrow(new RuntimeException("timeout"));
        assertThat(worker.deliver(10L, msg, 0, 3)).isFalse();
        verify(email, times(3)).send(msg);
        verify(deliveries).markFailed(10L, (short) 3, "timeout");
        assertThat(sleeps).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2));
    }

    @Test
    void permanentFailureStopsAtOnceAndUsesUpTheAttempts() {
        when(email.send(msg)).thenThrow(DeliveryException.permanent("SES 400: address not verified"));
        assertThat(worker.deliver(10L, msg, 0, 3)).isFalse();
        verify(email, times(1)).send(msg);
        verify(deliveries).markFailed(eq(10L), eq((short) 4), startsWith("SES 400"));
        verify(deliveries, never()).markSent(anyLong(), any());
    }

    @Test
    void neverExceedsMaxAttemptsAcrossRetries() {
        when(email.send(msg)).thenThrow(new RuntimeException("down"));
        worker.deliver(10L, msg, 3, 3);   // 3 used already, max 4
        verify(email, times(1)).send(msg);
        verify(deliveries).markFailed(eq(10L), anyShort(), eq("down"));
    }

    @Test
    void directMessagesHaveNoRowToUpdate() {
        when(email.send(any())).thenReturn("ses-3");
        worker.onQueued(new DeliveriesQueued(List.of(new DeliveriesQueued.Job(null, msg))));
        verify(email).send(msg);
        verify(deliveries, never()).markSent(any(), any());
    }
}
