package com.dailymarket.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.notification.client.CustomerClient;
import com.dailymarket.notification.client.CustomerClient.CustomerContact;
import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.domain.CustomerChannelPreference;
import com.dailymarket.notification.domain.DeliveryStatus;
import com.dailymarket.notification.domain.Notification;
import com.dailymarket.notification.domain.NotificationDelivery;
import com.dailymarket.notification.domain.NotificationTemplateContent;
import com.dailymarket.notification.domain.NotificationType;
import com.dailymarket.notification.domain.Topic;
import com.dailymarket.notification.repository.DeviceTokenRepository;
import com.dailymarket.notification.repository.NotificationDeliveryRepository;
import com.dailymarket.notification.repository.NotificationRepository;
import com.dailymarket.notification.repository.PreferenceRepository;
import com.dailymarket.notification.repository.TemplateContentRepository;
import com.dailymarket.notification.repository.TemplateRepository;
import com.dailymarket.notification.service.NotificationDispatcher.DispatchRequest;
import com.dailymarket.notification.service.channel.ChannelSender;
import com.dailymarket.notification.service.channel.ChannelSenders;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class NotificationDispatcherTest {

    TemplateRepository templates = mock(TemplateRepository.class);
    TemplateContentRepository contents = mock(TemplateContentRepository.class);
    NotificationRepository notifications = mock(NotificationRepository.class);
    NotificationDeliveryRepository deliveries = mock(NotificationDeliveryRepository.class);
    PreferenceRepository preferences = mock(PreferenceRepository.class);
    DeviceTokenRepository devices = mock(DeviceTokenRepository.class);
    CustomerClient customers = mock(CustomerClient.class);
    ChannelSender emailSender = mock(ChannelSender.class);
    org.springframework.context.ApplicationEventPublisher events = mock(org.springframework.context.ApplicationEventPublisher.class);
    NotificationDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        when(emailSender.channel()).thenReturn(Channel.EMAIL);
        when(emailSender.provider()).thenReturn("SES");
        when(emailSender.send(any())).thenReturn("ses-1");
        ChannelSenders senders = new ChannelSenders(List.of(emailSender), new MockEnvironment());
        dispatcher = new NotificationDispatcher(templates, contents, notifications, deliveries, preferences, devices,
                customers, senders, new TemplateRenderer(), events);
        when(notifications.save(any())).thenAnswer(i -> i.getArgument(0));
        when(deliveries.save(any())).thenAnswer(i -> i.getArgument(0));
        when(customers.contact(1L)).thenReturn(Optional.of(new CustomerContact(1L, "John Daily", "john@example.com", "+60102486720", "en", "active")));
        when(devices.findByCustomerId(1L)).thenReturn(List.of());
        when(templates.findByCode(any())).thenReturn(Optional.empty());
    }

    private DispatchRequest request(List<Channel> channels) {
        return new DispatchRequest(1L, "order.placed", NotificationType.ORDER, Map.of("orderId", "DM-1", "total", "RM10.00"),
                channels, UUID.randomUUID(), "DM-1", "#/account/orders/DM-1", null, "Order placed", "We received order {{orderId}} ({{total}}).");
    }

    @Test
    void defaultOrderChannelsArePushEmailAndWhatsappAndAreSentAfterCommit() {
        var result = dispatcher.dispatch(request(List.of())).orElseThrow();

        Notification n = result.notification();
        assertThat(n.getBody()).isEqualTo("We received order DM-1 (RM10.00).");
        assertThat(result.deliveries()).extracting(NotificationDelivery::getChannel)
                .containsExactlyInAnyOrder(Channel.PUSH, Channel.EMAIL, Channel.WHATSAPP);
        NotificationDelivery email = result.deliveries().stream().filter(d -> d.getChannel() == Channel.EMAIL).findFirst().orElseThrow();
        // queued in the transaction; the provider is only called by DeliveryWorker after commit
        assertThat(email.getStatus()).isEqualTo(DeliveryStatus.QUEUED);
        assertThat(email.getProvider()).isEqualTo("SES");
        verify(emailSender, never()).send(any());
        org.mockito.ArgumentCaptor<com.dailymarket.notification.service.delivery.DeliveriesQueued> queued =
                org.mockito.ArgumentCaptor.forClass(com.dailymarket.notification.service.delivery.DeliveriesQueued.class);
        verify(events).publishEvent(queued.capture());
        assertThat(queued.getValue().jobs()).extracting(j -> j.message().channel()).containsExactlyInAnyOrder(Channel.EMAIL, Channel.WHATSAPP);
        assertThat(queued.getValue().jobs()).filteredOn(j -> j.message().channel() == Channel.EMAIL)
                .singleElement().satisfies(j -> assertThat(j.message().to()).isEqualTo("john@example.com"));
        NotificationDelivery push = result.deliveries().stream().filter(d -> d.getChannel() == Channel.PUSH).findFirst().orElseThrow();
        assertThat(push.getStatus()).isEqualTo(DeliveryStatus.SUPPRESSED);   // no device registered
        assertThat(push.getLastError()).isEqualTo("NO_DEVICE");
    }

    @Test
    void customerOptOutIsHonouredEvenForExplicitChannels() {
        when(preferences.findByCustomerId(1L)).thenReturn(List.of(new CustomerChannelPreference(1L, Topic.ORDER, Channel.EMAIL, false)));

        var result = dispatcher.dispatch(request(List.of(Channel.EMAIL))).orElseThrow();

        assertThat(result.deliveries()).hasSize(1);
        assertThat(result.deliveries().get(0).getStatus()).isEqualTo(DeliveryStatus.SUPPRESSED);
        assertThat(result.deliveries().get(0).getLastError()).isEqualTo("OPTED_OUT");
        verify(emailSender, never()).send(any());
    }

    @Test
    void optedOutChannelIsSkippedWhenPreferencesDecide() {
        when(preferences.findByCustomerId(1L)).thenReturn(List.of(
                new CustomerChannelPreference(1L, Topic.ORDER, Channel.EMAIL, false),
                new CustomerChannelPreference(1L, Topic.ORDER, Channel.SMS, true)));

        var result = dispatcher.dispatch(request(List.of())).orElseThrow();

        assertThat(result.deliveries()).extracting(NotificationDelivery::getChannel).containsExactlyInAnyOrder(Channel.PUSH, Channel.SMS, Channel.WHATSAPP);
    }

    @Test
    void templateInCustomerLanguageWins() {
        var template = mock(com.dailymarket.notification.domain.NotificationTemplate.class);
        when(template.getId()).thenReturn(7L);
        when(templates.findByCode("order.placed")).thenReturn(Optional.of(template));
        when(contents.findByTemplateId(7L)).thenReturn(List.of(
                new NotificationTemplateContent(7L, "in_app", "en", "Order placed", "We received order {{orderId}}."),
                new NotificationTemplateContent(7L, "in_app", "ms", "Pesanan diterima", "Pesanan {{orderId}} diterima.")));
        when(customers.contact(1L)).thenReturn(Optional.of(new CustomerContact(1L, "Aina", null, null, "ms", "active")));

        var result = dispatcher.dispatch(request(List.of())).orElseThrow();

        assertThat(result.notification().getTitle()).isEqualTo("Pesanan diterima");
        assertThat(result.notification().getBody()).isEqualTo("Pesanan DM-1 diterima.");
        NotificationDelivery email = result.deliveries().stream().filter(d -> d.getChannel() == Channel.EMAIL).findFirst().orElseThrow();
        assertThat(email.getLastError()).isEqualTo("NO_ADDRESS");
    }

    @Test
    void unknownTemplateWithoutFallbackIsSkipped() {
        var r = new DispatchRequest(1L, "nope", NotificationType.ORDER, Map.of(), List.of(), null, null, null, null, null, null);
        assertThat(dispatcher.dispatch(r)).isEmpty();
        verify(notifications, never()).save(any());
    }

    @Test
    void duplicateEventIsIgnored() {
        DispatchRequest r = request(List.of());
        when(notifications.existsByCustomerIdAndSourceEventId(1L, r.sourceEventId())).thenReturn(true);
        assertThat(dispatcher.dispatch(r)).isEmpty();
        verify(notifications, never()).save(any());
    }
}
