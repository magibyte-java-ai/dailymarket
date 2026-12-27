package com.dailymarket.notification.service.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.notification.config.NotificationProperties;
import com.dailymarket.notification.domain.Channel;
import com.dailymarket.notification.service.channel.ChannelSender.OutboundMessage;
import com.dailymarket.notification.service.channel.ses.SesEmailSender;
import com.dailymarket.notification.service.channel.sns.SnsSmsSender;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SendEmailResponse;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.model.PublishRequest;
import software.amazon.awssdk.services.sns.model.PublishResponse;
import software.amazon.awssdk.services.sns.model.SnsException;

/** SES v2 and SNS adapters against mocked SDK clients. */
class AwsSendersTest {

    static OutboundMessage email(String to) {
        return new OutboundMessage(1L, Channel.EMAIL, to, null, "en", "Out for delivery", "Order DM-1 is on the way.", null, "/account/orders/DM-1");
    }

    static OutboundMessage sms(String to) {
        return new OutboundMessage(null, Channel.SMS, to, null, "en", null, "Your DailyMarket code is 123456.", null, null);
    }

    @Test
    void sesSendsPlainTextWithFromAndConfigurationSet() {
        SesV2Client ses = mock(SesV2Client.class);
        when(ses.sendEmail(any(SendEmailRequest.class))).thenReturn(SendEmailResponse.builder().messageId("ses-123").build());
        NotificationProperties.Ses cfg = new NotificationProperties.Ses();
        cfg.setFromAddress("DailyMarket <no-reply@dailymarket.com.my>");
        cfg.setConfigurationSet("dm-transactional");

        String id = new SesEmailSender(ses, cfg).send(email("john@example.com"));

        assertThat(id).isEqualTo("ses-123");
        ArgumentCaptor<SendEmailRequest> req = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(ses).sendEmail(req.capture());
        assertThat(req.getValue().fromEmailAddress()).isEqualTo("DailyMarket <no-reply@dailymarket.com.my>");
        assertThat(req.getValue().destination().toAddresses()).containsExactly("john@example.com");
        assertThat(req.getValue().configurationSetName()).isEqualTo("dm-transactional");
        assertThat(req.getValue().content().simple().subject().data()).isEqualTo("Out for delivery");
        assertThat(req.getValue().content().simple().body().text().data()).contains("Order DM-1 is on the way.").contains("/account/orders/DM-1");
    }

    @Test
    void sesErrorsAreClassified() {
        SesV2Client ses = mock(SesV2Client.class);
        NotificationProperties.Ses cfg = new NotificationProperties.Ses();
        cfg.setFromAddress("no-reply@dailymarket.com.my");
        SesEmailSender sender = new SesEmailSender(ses, cfg);

        when(ses.sendEmail(any(SendEmailRequest.class))).thenThrow((SesV2Exception) SesV2Exception.builder().statusCode(400)
                .awsErrorDetails(AwsErrorDetails.builder().errorMessage("Email address is not verified").build()).build());
        assertThatThrownBy(() -> sender.send(email("x@example.com")))
                .isInstanceOfSatisfying(DeliveryException.class, e -> assertThat(e.isRetryable()).isFalse());

        when(ses.sendEmail(any(SendEmailRequest.class))).thenThrow((SesV2Exception) SesV2Exception.builder().statusCode(429).build());
        assertThatThrownBy(() -> sender.send(email("x@example.com")))
                .isInstanceOfSatisfying(DeliveryException.class, e -> assertThat(e.isRetryable()).isTrue());

        when(ses.sendEmail(any(SendEmailRequest.class))).thenThrow(SdkClientException.create("connect timed out"));
        assertThatThrownBy(() -> sender.send(email("x@example.com")))
                .isInstanceOfSatisfying(DeliveryException.class, e -> assertThat(e.isRetryable()).isTrue());

        assertThatThrownBy(() -> sender.send(email(null)))
                .isInstanceOfSatisfying(DeliveryException.class, e -> assertThat(e.isRetryable()).isFalse());
    }

    @Test
    void snsPublishesTransactionalSmsInE164() {
        SnsClient sns = mock(SnsClient.class);
        when(sns.publish(any(PublishRequest.class))).thenReturn(PublishResponse.builder().messageId("sns-9").build());
        NotificationProperties.Sns cfg = new NotificationProperties.Sns();
        cfg.setSenderId("DailyMkt");

        String id = new SnsSmsSender(sns, cfg).send(sms("012-345 6789"));

        assertThat(id).isEqualTo("sns-9");
        ArgumentCaptor<PublishRequest> req = ArgumentCaptor.forClass(PublishRequest.class);
        verify(sns).publish(req.capture());
        assertThat(req.getValue().phoneNumber()).isEqualTo("+60123456789");
        assertThat(req.getValue().message()).isEqualTo("Your DailyMarket code is 123456.");
        assertThat(req.getValue().messageAttributes().get("AWS.SNS.SMS.SMSType").stringValue()).isEqualTo("Transactional");
        assertThat(req.getValue().messageAttributes().get("AWS.SNS.SMS.SenderID").stringValue()).isEqualTo("DailyMkt");
    }

    @Test
    void snsRejectsBadNumbersWithoutCallingAws() {
        SnsClient sns = mock(SnsClient.class);
        assertThatThrownBy(() -> new SnsSmsSender(sns, new NotificationProperties.Sns()).send(sms("hello")))
                .isInstanceOfSatisfying(DeliveryException.class, e -> assertThat(e.isRetryable()).isFalse());
        verify(sns, never()).publish(any(PublishRequest.class));

        when(sns.publish(any(PublishRequest.class))).thenThrow((SnsException) SnsException.builder().statusCode(500).build());
        assertThatThrownBy(() -> new SnsSmsSender(sns, new NotificationProperties.Sns()).send(sms("+60123456789")))
                .isInstanceOfSatisfying(DeliveryException.class, e -> assertThat(e.isRetryable()).isTrue());
    }
}
