package com.dailymarket.notification.service;

import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.domain.Notification;
import com.dailymarket.notification.domain.NotificationDelivery;
import com.dailymarket.notification.domain.NotificationType;
import com.dailymarket.notification.domain.Topic;
import com.dailymarket.notification.dto.NotificationDtos.ChannelSwitches;
import com.dailymarket.notification.dto.NotificationDtos.MarkReadRequest;
import com.dailymarket.notification.dto.NotificationDtos.NotificationPage;
import com.dailymarket.notification.dto.NotificationDtos.NotificationView;
import com.dailymarket.notification.dto.NotificationDtos.PreferencesRequest;
import com.dailymarket.notification.dto.NotificationDtos.SendRequest;
import com.dailymarket.notification.dto.NotificationDtos.SendResult;
import com.dailymarket.notification.mapper.NotificationMapper;
import com.dailymarket.notification.repository.DeviceTokenRepository;
import com.dailymarket.notification.repository.NotificationDeliveryRepository;
import com.dailymarket.notification.repository.NotificationRepository;
import com.dailymarket.notification.repository.PreferenceRepository;
import com.dailymarket.notification.service.NotificationDispatcher.DispatchRequest;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.web.PageQuery;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;
    private final PreferenceRepository preferences;
    private final DeviceTokenRepository devices;
    private final NotificationDispatcher dispatcher;
    private final NotificationMapper mapper;

    public NotificationService(NotificationRepository notifications, NotificationDeliveryRepository deliveries,
                               PreferenceRepository preferences, DeviceTokenRepository devices,
                               NotificationDispatcher dispatcher, NotificationMapper mapper) {
        this.notifications = notifications;
        this.deliveries = deliveries;
        this.preferences = preferences;
        this.devices = devices;
        this.dispatcher = dispatcher;
        this.mapper = mapper;
    }

    /** notifications.list: newest first; {@code meta.unread} is the bell badge. */
    @Transactional(readOnly = true)
    public NotificationPage list(Long customerId, boolean unreadOnly, PageQuery q) {
        Pageable pageable = q.toPageable(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        Page<Notification> page = unreadOnly
                ? notifications.findByCustomerIdAndReadAtIsNull(customerId, pageable)
                : notifications.findByCustomerId(customerId, pageable);
        Map<Long, List<String>> channels = page.isEmpty() ? Map.of()
                : deliveries.findByNotificationIdIn(page.getContent().stream().map(Notification::getId).toList()).stream()
                        .collect(Collectors.groupingBy(NotificationDelivery::getNotificationId, LinkedHashMap::new,
                                Collectors.mapping(d -> d.getChannel().dbValue(), Collectors.collectingAndThen(Collectors.toList(),
                                        l -> l.stream().distinct().toList()))));
        List<NotificationView> items = page.getContent().stream()
                .map(n -> mapper.toView(n, channels.getOrDefault(n.getId(), List.of())))
                .toList();
        long unread = notifications.countByCustomerIdAndReadAtIsNull(customerId);
        return new NotificationPage(items, new NotificationPage.Meta(page.getNumber() + 1, page.getSize(), page.getTotalElements(), unread));
    }

    /** notifications.read: only the caller's own notifications are touched; unknown ids are ignored. */
    @Transactional
    public long markRead(Long customerId, MarkReadRequest req) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (!Boolean.TRUE.equals(req.all()) && (req.ids() == null || req.ids().isEmpty())) {
            throw ApiException.validation("ids", "Choose which notifications to mark as read");
        }
        if (Boolean.TRUE.equals(req.all())) {
            notifications.markAllRead(customerId, now);
        } else {
            List<UUID> ids = new ArrayList<>();
            for (String id : req.ids()) {
                try {
                    ids.add(UUID.fromString(id.startsWith("nt_") ? id.substring(3) : id));
                } catch (IllegalArgumentException e) {
                    throw ApiException.validation("ids", "Unknown notification id: " + id);
                }
            }
            notifications.markRead(customerId, ids, now);
        }
        return notifications.countByCustomerIdAndReadAtIsNull(customerId);
    }

    /**
     * notifications.prefs: the web app sends every type and channel; a topic or channel left out keeps its current
     * setting. @return the choices now in force ({ order: { email, sms, whatsapp, push }, promo, stock }).
     */
    @Transactional
    public Map<String, Map<String, Boolean>> savePreferences(Long customerId, PreferencesRequest req) {
        if (req.order() == null && req.promo() == null && req.stock() == null) {
            throw ApiException.validation("prefs", "Send a choice for every notification type and channel");
        }
        long version = System.currentTimeMillis();
        save(customerId, Topic.ORDER, req.order(), version);
        save(customerId, Topic.PROMO, req.promo(), version);
        save(customerId, Topic.STOCK, req.stock(), version);
        return preferences(customerId);
    }

    /** Effective switches per topic and channel (the customer's choice, else the topic default). */
    @Transactional(readOnly = true)
    public Map<String, Map<String, Boolean>> preferences(Long customerId) {
        Map<String, Map<String, Boolean>> out = new LinkedHashMap<>();
        for (Topic t : Topic.values()) {
            Map<Channel, Boolean> sw = dispatcher.channelSwitches(customerId, t);
            Map<String, Boolean> row = new LinkedHashMap<>();
            for (Channel c : List.of(Channel.EMAIL, Channel.SMS, Channel.WHATSAPP, Channel.PUSH)) row.put(c.dbValue(), sw.get(c));
            out.put(t.dbValue(), row);
        }
        return out;
    }

    private void save(Long customerId, Topic topic, ChannelSwitches s, long version) {
        if (s == null) return;
        Map<Channel, Boolean> values = new LinkedHashMap<>();
        values.put(Channel.EMAIL, s.email());
        values.put(Channel.SMS, s.sms());
        values.put(Channel.WHATSAPP, s.whatsapp());
        values.put(Channel.PUSH, s.push());
        values.forEach((channel, on) -> {
            if (on != null) preferences.upsert(customerId, topic.dbValue(), channel.dbValue(), on, version);
        });
    }

    /**
     * notifications.send (admin, Marketing &gt; Send notification): the web app's template catalogue
     * ({@link AdminTemplates}) or a stored template; the bell item is stored and the channels are sent after commit.
     * Channels default to push, like the web app.
     */
    @Transactional
    public SendResult send(SendRequest req) {
        Map<String, String> params = new LinkedHashMap<>();
        if (req.data() != null) req.data().forEach((k, v) -> params.put(k, v == null ? "" : String.valueOf(v).trim()));
        List<Channel> channels = req.channels() == null ? List.of(Channel.PUSH) : req.channels().stream().map(Channel::of).toList();
        if (channels.isEmpty()) throw ApiException.validation("channels", "Pick at least one channel");
        String orderNumber = params.get("orderId") == null || params.get("orderId").isBlank() ? null : params.get("orderId");
        AdminTemplates.Text text = AdminTemplates.text(req.template(), params);
        var result = dispatcher.dispatch(new DispatchRequest(req.customerId(), req.template(), NotificationType.of(req.type()),
                params, channels, null, orderNumber, orderNumber == null ? emptyToNull(params.get("link")) : "/account/orders/" + orderNumber,
                null, text.title(), text.body()));
        if (result.isEmpty()) throw ApiException.notFound("template", req.template());
        return new SendResult(true, result.get().deliveries().stream().map(NotificationDelivery::apiId).toList());
    }

    private static String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    /** CUSTOMER_DELETED (PDPA): purge everything about the customer. */
    @Transactional
    public void deleteCustomer(Long customerId) {
        int n = notifications.deleteAllForCustomer(customerId);
        int p = preferences.deleteAllForCustomer(customerId);
        int d = devices.deleteAllForCustomer(customerId);
        log.info("Customer {} erased: {} notifications, {} preferences, {} devices", customerId, n, p, d);
    }
}
