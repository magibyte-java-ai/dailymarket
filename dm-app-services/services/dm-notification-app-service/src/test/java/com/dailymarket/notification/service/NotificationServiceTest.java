package com.dailymarket.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.domain.Topic;
import com.dailymarket.notification.dto.NotificationDtos.ChannelSwitches;
import com.dailymarket.notification.dto.NotificationDtos.PreferencesRequest;
import com.dailymarket.notification.dto.NotificationDtos.SendRequest;
import com.dailymarket.notification.mapper.NotificationMapper;
import com.dailymarket.notification.repository.DeviceTokenRepository;
import com.dailymarket.notification.repository.NotificationDeliveryRepository;
import com.dailymarket.notification.repository.NotificationRepository;
import com.dailymarket.notification.repository.PreferenceRepository;
import com.dailymarket.notification.service.NotificationDispatcher.DispatchRequest;
import com.dailymarket.platform.error.ApiException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;

/** notifications.send / prefs and the bell view, as the web app expects them. */
class NotificationServiceTest {

    NotificationDispatcher dispatcher = mock(NotificationDispatcher.class);
    PreferenceRepository preferences = mock(PreferenceRepository.class);
    NotificationService service = new NotificationService(mock(NotificationRepository.class), mock(NotificationDeliveryRepository.class),
            preferences, mock(DeviceTokenRepository.class), dispatcher, mock(NotificationMapper.class));

    @Test
    void sendFillsTheAdminTemplateAndDefaultsToPush() {
        when(dispatcher.dispatch(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.send(new SendRequest("usr_1", "order", "order.delayed", null, Map.of("orderId", "DM-888801"))))
                .isInstanceOf(ApiException.class);   // empty result (duplicate) is reported, but the request is what we check
        ArgumentCaptor<DispatchRequest> r = ArgumentCaptor.forClass(DispatchRequest.class);
        verify(dispatcher).dispatch(r.capture());
        assertThat(r.getValue().customerId()).isEqualTo(1L);
        assertThat(r.getValue().channels()).containsExactly(Channel.PUSH);
        assertThat(r.getValue().fallbackTitle()).isEqualTo("Your order is running late");
        assertThat(r.getValue().fallbackBody()).isEqualTo("Sorry, order DM-888801 is delayed. We'll update you soon.");
        assertThat(r.getValue().link()).isEqualTo("/account/orders/DM-888801");
        assertThat(r.getValue().orderNumber()).isEqualTo("DM-888801");
    }

    @Test
    void customTemplateAndEmptyChannels() {
        when(dispatcher.dispatch(any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.send(new SendRequest("usr_2", "promo", "custom", List.of(), Map.of())))
                .satisfies(e -> assertThat(((ApiException) e).fields()).containsKey("channels"));
        assertThat(AdminTemplates.text("custom", Map.of("title", "Weekend", "text", "15% off"))).isEqualTo(new AdminTemplates.Text("Weekend", "15% off"));
        assertThat(AdminTemplates.text("promo.flash_sale", Map.of())).isEqualTo(new AdminTemplates.Text("Flash sale: {title}", "{text}"));
        assertThat(AdminTemplates.text("unknown.tpl", Map.of("text", "x"))).isEqualTo(new AdminTemplates.Text("unknown.tpl", "x"));
    }

    @Test
    void preferencesAnswerEveryTypeAndChannel() {
        for (Topic t : Topic.values()) {
            Map<Channel, Boolean> sw = new EnumMap<>(Channel.class);
            for (Channel c : Channel.values()) sw.put(c, t.enabledByDefault(c));
            when(dispatcher.channelSwitches(1L, t)).thenReturn(sw);
        }
        var prefs = service.savePreferences(1L, new PreferencesRequest(new ChannelSwitches(true, false, true, true), null, null));
        assertThat(prefs).containsOnlyKeys("order", "promo", "stock");
        assertThat(prefs.get("order")).containsExactly(Map.entry("email", true), Map.entry("sms", false),
                Map.entry("whatsapp", true), Map.entry("push", true));
        assertThat(prefs.get("promo")).containsEntry("whatsapp", false).containsEntry("email", true);
        assertThatThrownBy(() -> service.savePreferences(1L, new PreferencesRequest(null, null, null)))
                .satisfies(e -> assertThat(((ApiException) e).fields()).containsKey("prefs"));
    }

    @Test
    void bellViewMapsTypesAndLinks() {
        NotificationMapper mapper = Mappers.getMapper(NotificationMapper.class);
        assertThat(mapper.bellType(com.dailymarket.notification.domain.NotificationType.WALLET)).isEqualTo("order");
        assertThat(mapper.bellType(com.dailymarket.notification.domain.NotificationType.REVIEW)).isEqualTo("promo");
        assertThat(mapper.bellType(com.dailymarket.notification.domain.NotificationType.STOCK)).isEqualTo("stock");
        assertThat(mapper.appLink("#/account/orders/DM-1")).isEqualTo("/account/orders/DM-1");
        assertThat(mapper.appLink("/shop")).isEqualTo("/shop");
    }
}
