package com.dailymarket.notification.service.channel.ses;

import com.dailymarket.notification.config.NotificationProperties;
import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.service.channel.ChannelSender;
import com.dailymarket.notification.service.channel.DeliveryException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.Body;
import software.amazon.awssdk.services.sesv2.model.Content;
import software.amazon.awssdk.services.sesv2.model.Destination;
import software.amazon.awssdk.services.sesv2.model.EmailContent;
import software.amazon.awssdk.services.sesv2.model.Message;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SendEmailResponse;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;

/** E-mail through Amazon SES v2 (SendEmail, simple content: plain text). NOTIFY_EMAIL_PROVIDER=ses. */
public class SesEmailSender implements ChannelSender {

    private final SesV2Client ses;
    private final NotificationProperties.Ses config;

    public SesEmailSender(SesV2Client ses, NotificationProperties.Ses config) {
        this.ses = ses;
        this.config = config;
    }

    @Override
    public Channel channel() {
        return Channel.EMAIL;
    }

    @Override
    public String provider() {
        return "SES";
    }

    @Override
    public String send(OutboundMessage m) {
        if (m.to() == null || m.to().isBlank()) throw DeliveryException.permanent("No e-mail address");
        String subject = m.subject() == null || m.subject().isBlank() ? "DailyMarket" : m.subject();
        String text = m.body() == null ? "" : m.body();
        if (m.link() != null && !m.link().isBlank() && !text.contains(m.link())) text = text + "\n\n" + m.link();
        SendEmailRequest.Builder req = SendEmailRequest.builder()
                .fromEmailAddress(config.getFromAddress())
                .destination(Destination.builder().toAddresses(m.to()).build())
                .content(EmailContent.builder().simple(Message.builder()
                        .subject(Content.builder().data(subject).charset("UTF-8").build())
                        .body(Body.builder().text(Content.builder().data(text).charset("UTF-8").build()).build())
                        .build()).build());
        if (config.getConfigurationSet() != null && !config.getConfigurationSet().isBlank()) {
            req.configurationSetName(config.getConfigurationSet());
        }
        try {
            SendEmailResponse res = ses.sendEmail(req.build());
            return res.messageId();
        } catch (SesV2Exception e) {
            int status = e.statusCode();
            String msg = "SES " + status + ": " + (e.awsErrorDetails() == null ? e.getMessage() : e.awsErrorDetails().errorMessage());
            throw new DeliveryException(msg, DeliveryException.retryableStatus(status), e);
        } catch (SdkClientException e) {
            throw DeliveryException.temporary("SES unreachable: " + e.getMessage(), e);
        }
    }
}
