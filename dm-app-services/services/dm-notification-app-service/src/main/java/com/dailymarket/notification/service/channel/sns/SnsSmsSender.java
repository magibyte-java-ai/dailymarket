package com.dailymarket.notification.service.channel.sns;

import com.dailymarket.notification.config.NotificationProperties;
import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.service.channel.ChannelSender;
import com.dailymarket.notification.service.channel.DeliveryException;
import java.util.LinkedHashMap;
import java.util.Map;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.MessageAttributeValue;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.SnsException;

/** SMS through Amazon SNS (Publish to a phone number, E.164). NOTIFY_SMS_PROVIDER=sns. */
public class SnsSmsSender implements ChannelSender {

    /** SMS bodies are capped so a long template can't become dozens of billed segments. */
    static final int MAX_LENGTH = 480;

    private final SnsClient sns;
    private final NotificationProperties.Sns config;

    public SnsSmsSender(SnsClient sns, NotificationProperties.Sns config) {
        this.sns = sns;
        this.config = config;
    }

    @Override
    public Channel channel() {
        return Channel.SMS;
    }

    @Override
    public String provider() {
        return "SNS";
    }

    @Override
    public String send(OutboundMessage m) {
        String phone = e164(m.to());
        if (phone == null) throw DeliveryException.permanent("Not a phone number");
        String body = m.body() == null ? "" : m.body();
        if (body.length() > MAX_LENGTH) body = body.substring(0, MAX_LENGTH - 1) + "…";
        Map<String, MessageAttributeValue> attrs = new LinkedHashMap<>();
        attrs.put("AWS.SNS.SMS.SMSType", string(config.getSmsType() == null ? "Transactional" : config.getSmsType()));
        if (config.getSenderId() != null && !config.getSenderId().isBlank()) attrs.put("AWS.SNS.SMS.SenderID", string(config.getSenderId()));
        try {
            return sns.publish(PublishRequest.builder().phoneNumber(phone).message(body).messageAttributes(attrs).build()).messageId();
        } catch (SnsException e) {
            int status = e.statusCode();
            String msg = "SNS " + status + ": " + (e.awsErrorDetails() == null ? e.getMessage() : e.awsErrorDetails().errorMessage());
            throw new DeliveryException(msg, DeliveryException.retryableStatus(status), e);
        } catch (SdkClientException e) {
            throw DeliveryException.temporary("SNS unreachable: " + e.getMessage(), e);
        }
    }

    private static MessageAttributeValue string(String v) {
        return MessageAttributeValue.builder().dataType("String").stringValue(v).build();
    }

    /** "+60123456789" stays; "60123456789" / "0123456789" (Malaysia) become "+60123456789"; anything else null. */
    static String e164(String raw) {
        if (raw == null) return null;
        String p = raw.replaceAll("[\\s\\-().]", "");
        if (p.startsWith("+")) return p.matches("^\\+[1-9][0-9]{7,14}$") ? p : null;
        if (p.startsWith("60")) p = "+" + p;
        else if (p.startsWith("0")) p = "+6" + p;
        else return null;
        return p.matches("^\\+60[0-9]{8,10}$") ? p : null;
    }
}
