package com.dailymarket.notification.service;

import com.dailymarket.notification.client.CustomerClient;
import com.dailymarket.notification.client.CustomerClient.CustomerContact;
import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.domain.CustomerChannelPreference;
import com.dailymarket.notification.domain.DeviceToken;
import com.dailymarket.notification.domain.Notification;
import com.dailymarket.notification.domain.NotificationDelivery;
import com.dailymarket.notification.domain.NotificationTemplate;
import com.dailymarket.notification.domain.NotificationTemplateContent;
import com.dailymarket.notification.domain.NotificationType;
import com.dailymarket.notification.domain.Topic;
import com.dailymarket.notification.repository.DeviceTokenRepository;
import com.dailymarket.notification.repository.NotificationDeliveryRepository;
import com.dailymarket.notification.repository.NotificationRepository;
import com.dailymarket.notification.repository.PreferenceRepository;
import com.dailymarket.notification.repository.TemplateContentRepository;
import com.dailymarket.notification.repository.TemplateRepository;
import com.dailymarket.notification.service.channel.ChannelSender;
import com.dailymarket.notification.service.channel.ChannelSender.OutboundMessage;
import com.dailymarket.notification.service.channel.ChannelSenders;
import com.dailymarket.notification.service.delivery.DeliveriesQueued;
import org.springframework.context.ApplicationEventPublisher;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Renders a template in the customer's language, stores the in-app notification and delivers it on the
 * customer's channels (push / e-mail / SMS / WhatsApp), recording one notification_deliveries row per channel.
 *
 * <p>Channel choice: when the caller names channels, those are used but a channel the customer switched off is
 * recorded as {@code suppressed}; otherwise the customer's preferences for the notification's topic decide
 * (defaults per {@link Topic} when they never chose).
 *
 * <p>Providers are never called inside the transaction: each deliverable row is stored {@code queued} and a
 * {@link DeliveriesQueued} event hands it to {@link com.dailymarket.notification.service.delivery.DeliveryWorker},
 * which sends after commit (with retries) and records sent / failed; the
 * {@link com.dailymarket.notification.service.delivery.DeliverySweeper} retries rows left queued or failed.
 */
@Service
public class NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    public record DispatchRequest(
            Long customerId, String templateCode, NotificationType type, Map<String, String> params,
            List<Channel> channels, UUID sourceEventId, String orderNumber, String link, String language,
            String fallbackTitle, String fallbackBody) {}

    public record DispatchResult(Notification notification, List<NotificationDelivery> deliveries) {}

    private final TemplateRepository templates;
    private final TemplateContentRepository contents;
    private final NotificationRepository notifications;
    private final NotificationDeliveryRepository deliveries;
    private final PreferenceRepository preferences;
    private final DeviceTokenRepository devices;
    private final CustomerClient customers;
    private final ChannelSenders senders;
    private final TemplateRenderer renderer;
    private final ApplicationEventPublisher events;

    public NotificationDispatcher(TemplateRepository templates, TemplateContentRepository contents,
                                  NotificationRepository notifications, NotificationDeliveryRepository deliveries,
                                  PreferenceRepository preferences, DeviceTokenRepository devices,
                                  CustomerClient customers, ChannelSenders senders, TemplateRenderer renderer,
                                  ApplicationEventPublisher events) {
        this.events = events;
        this.templates = templates;
        this.contents = contents;
        this.notifications = notifications;
        this.deliveries = deliveries;
        this.preferences = preferences;
        this.devices = devices;
        this.customers = customers;
        this.senders = senders;
        this.renderer = renderer;
    }

    /** @return empty when there is nothing to send (unknown template without fallback text, or a duplicate event). */
    @Transactional
    public Optional<DispatchResult> dispatch(DispatchRequest r) {
        if (r.customerId() == null) throw new IllegalArgumentException("customerId is required");
        if (r.sourceEventId() != null && notifications.existsByCustomerIdAndSourceEventId(r.customerId(), r.sourceEventId())) {
            log.debug("Notification for event {} already exists", r.sourceEventId());
            return Optional.empty();
        }
        NotificationTemplate template = r.templateCode() == null ? null : templates.findByCode(r.templateCode()).orElse(null);
        List<NotificationTemplateContent> texts = template == null ? List.of() : contents.findByTemplateId(template.getId());
        if (template == null && (r.fallbackTitle() == null || r.fallbackBody() == null)) {
            log.warn("No template '{}' and no fallback text: notification for customer {} skipped", r.templateCode(), r.customerId());
            return Optional.empty();
        }

        Supplier<Optional<CustomerContact>> contact = memo(() -> customers.contact(r.customerId()));
        String language = TemplateRenderer.normaliseLanguage(r.language() != null ? r.language()
                : contact.get().map(CustomerContact::language).orElse(null));
        Map<String, String> params = r.params() == null ? Map.of() : r.params();

        Optional<NotificationTemplateContent> inApp = renderer.pick(texts, NotificationTemplateContent.IN_APP, language);
        String title = renderer.render(inApp.map(NotificationTemplateContent::getSubject).orElse(r.fallbackTitle()), params);
        String body = renderer.render(inApp.map(NotificationTemplateContent::getBody).orElse(r.fallbackBody()), params);
        if (title == null || title.isBlank()) title = r.templateCode();

        Notification n = notifications.save(new Notification(r.customerId(), r.type(), template == null ? null : template.getId(),
                title, body, r.link(), r.orderNumber(), r.sourceEventId()));

        Map<Channel, Boolean> prefs = channelSwitches(r.customerId(), r.type().topic());
        boolean explicit = r.channels() != null && !r.channels().isEmpty();
        Set<Channel> candidates = explicit ? new LinkedHashSet<>(r.channels()) : new LinkedHashSet<>(List.of(Channel.values()));

        List<NotificationDelivery> out = new ArrayList<>();
        List<PendingSend> pending = new ArrayList<>();
        for (Channel channel : candidates) {
            boolean enabled = prefs.get(channel);
            if (!enabled && !explicit) continue;
            ChannelSender sender = senders.forChannel(channel);
            NotificationDelivery d = new NotificationDelivery(n.getId(), channel, sender.provider());
            if (!enabled) {
                d.suppressed("OPTED_OUT");
            } else {
                Optional<NotificationTemplateContent> text = renderer.pick(texts, channel.dbValue(), language);
                String subject = text.map(NotificationTemplateContent::getSubject).map(s -> renderer.render(s, params)).orElse(title);
                String message = text.map(NotificationTemplateContent::getBody).map(s -> renderer.render(s, params)).orElse(body);
                OutboundMessage m = outbound(d, r.customerId(), channel, contact, language, subject, message,
                        text.map(NotificationTemplateContent::getProviderTemplate).orElse(null), r.link());
                if (m != null) pending.add(new PendingSend(d, m));
            }
            out.add(deliveries.save(d));
        }
        if (!pending.isEmpty()) {
            // ids are known after save; sent only after this transaction commits
            events.publishEvent(new DeliveriesQueued(pending.stream()
                    .map(p -> new DeliveriesQueued.Job(p.delivery().getId(), p.message())).toList()));
        }
        log.debug("Notification {} ({}) for customer {}: {} delivery row(s)", n.getPublicId(), r.templateCode(), r.customerId(), out.size());
        return Optional.of(new DispatchResult(n, out));
    }

    /**
     * Messages to someone who is not a customer yet (e.g. the sign-up OTP SMS): sent directly to
     * {@code params.phone} / {@code params.email}, not stored (notifications.customer_id is required).
     */
    public int sendDirect(String templateCode, Map<String, String> params, List<Channel> channels,
                          String fallbackTitle, String fallbackBody) {
        Map<String, String> p = params == null ? Map.of() : params;
        String language = TemplateRenderer.normaliseLanguage(p.get("lang"));
        List<NotificationTemplateContent> texts = templates.findByCode(templateCode)
                .map(t -> contents.findByTemplateId(t.getId())).orElse(List.of());
        int sent = 0;
        List<DeliveriesQueued.Job> jobs = new ArrayList<>();
        for (Channel channel : channels == null || channels.isEmpty() ? List.of(Channel.SMS) : channels) {
            String to = channel == Channel.EMAIL ? p.get("email") : p.get("phone");
            if (to == null || channel == Channel.PUSH) continue;
            Optional<NotificationTemplateContent> text = renderer.pick(texts, channel.dbValue(), language);
            String subject = renderer.render(text.map(NotificationTemplateContent::getSubject).orElse(fallbackTitle), p);
            String body = renderer.render(text.map(NotificationTemplateContent::getBody).orElse(fallbackBody), p);
            if (body == null) continue;
            jobs.add(new DeliveriesQueued.Job(null, new OutboundMessage(null, channel, to, null, language, subject, body, null, null)));
            sent++;
        }
        if (!jobs.isEmpty()) events.publishEvent(new DeliveriesQueued(jobs));
        return sent;
    }

    private record PendingSend(NotificationDelivery delivery, OutboundMessage message) {}

    /** The message to send for a queued row, or null when the row was suppressed (no address / device). */
    private OutboundMessage outbound(NotificationDelivery d, Long customerId, Channel channel,
                                     Supplier<Optional<CustomerContact>> contact, String language, String subject, String body,
                                     String providerTemplate, String link) {
        String to = null;
        List<Long> deviceIds = null;
        switch (channel) {
            case EMAIL -> to = contact.get().map(CustomerContact::email).orElse(null);
            case SMS, WHATSAPP -> to = contact.get().map(CustomerContact::phone).orElse(null);
            case PUSH -> deviceIds = devices.findByCustomerId(customerId).stream().map(DeviceToken::getId).toList();
        }
        if (channel == Channel.PUSH ? deviceIds.isEmpty() : (to == null || to.isBlank())) {
            d.suppressed(channel == Channel.PUSH ? "NO_DEVICE" : "NO_ADDRESS");
            return null;
        }
        return new OutboundMessage(customerId, channel, to, deviceIds, language, subject, body, providerTemplate, link);
    }

    /** Effective on/off per channel for a topic: the customer's choice, else the topic default. */
    Map<Channel, Boolean> channelSwitches(Long customerId, Topic topic) {
        Map<Channel, Boolean> result = new EnumMap<>(Channel.class);
        for (Channel c : Channel.values()) result.put(c, topic.enabledByDefault(c));
        for (CustomerChannelPreference p : preferences.findByCustomerId(customerId)) {
            if (p.getTopic() == topic) result.put(p.getChannel(), p.isEnabled());
        }
        return result;
    }

    private static <T> Supplier<T> memo(Supplier<T> s) {
        return new Supplier<>() {
            private T value;
            private boolean done;

            @Override
            public T get() {
                if (!done) {
                    value = s.get();
                    done = true;
                }
                return value;
            }
        };
    }
}
