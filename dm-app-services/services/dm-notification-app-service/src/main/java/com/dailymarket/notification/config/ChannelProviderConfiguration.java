package com.dailymarket.notification.config;

import com.dailymarket.notification.service.channel.fcm.FcmAccessTokens;
import com.dailymarket.notification.service.channel.fcm.FcmPushSender;
import com.dailymarket.notification.service.channel.fcm.PushTokenCipher;
import com.dailymarket.notification.service.channel.ses.SesEmailSender;
import com.dailymarket.notification.service.channel.sns.SnsSmsSender;
import com.dailymarket.notification.service.channel.whatsapp.WhatsAppSender;
import com.dailymarket.notification.repository.DeviceTokenRepository;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.SesV2ClientBuilder;
import software.amazon.awssdk.services.sns.SnsClient;
import software.amazon.awssdk.services.sns.SnsClientBuilder;

/**
 * Real channel senders, each created only when its provider is selected (otherwise the channel logs, see
 * {@code ChannelSenders}). Missing settings fail at startup rather than dropping messages later.
 * <pre>
 * NOTIFY_EMAIL_PROVIDER=ses      AWS_REGION, SES_FROM_ADDRESS [, SES_CONFIGURATION_SET]
 * NOTIFY_SMS_PROVIDER=sns        AWS_REGION [, SNS_SMS_SENDER_ID, SNS_SMS_TYPE]
 * NOTIFY_PUSH_PROVIDER=fcm       FCM_CREDENTIALS_JSON or FCM_CREDENTIALS_FILE [, FCM_PROJECT_ID], NOTIFY_PUSH_TOKEN_KEY
 * NOTIFY_WHATSAPP_PROVIDER=whatsapp  WHATSAPP_TOKEN, WHATSAPP_PHONE_NUMBER_ID [, WHATSAPP_API_VERSION]
 * AWS credentials: the SDK default chain (AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY, web identity / IRSA, instance role).
 * </pre>
 */
@Configuration
@EnableConfigurationProperties(NotificationProperties.class)
public class ChannelProviderConfiguration {

    static final String PREFIX = "dm.notification.channels.";

    // ------------------------------------------------------------------ e-mail: Amazon SES v2

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = PREFIX + "email.provider", havingValue = "ses")
    public SesV2Client sesV2Client(NotificationProperties props) {
        SesV2ClientBuilder b = SesV2Client.builder()
                .region(Region.of(props.getAws().getRegion()))
                .credentialsProvider(DefaultCredentialsProvider.builder().build());
        if (notBlank(props.getAws().getEndpoint())) b.endpointOverride(URI.create(props.getAws().getEndpoint()));
        return b.build();
    }

    @Bean
    @ConditionalOnProperty(name = PREFIX + "email.provider", havingValue = "ses")
    public SesEmailSender sesEmailSender(SesV2Client ses, NotificationProperties props) {
        require(props.getSes().getFromAddress(), "SES_FROM_ADDRESS (dm.notification.ses.from-address)");
        return new SesEmailSender(ses, props.getSes());
    }

    // ------------------------------------------------------------------ SMS: Amazon SNS

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = PREFIX + "sms.provider", havingValue = "sns")
    public SnsClient snsClient(NotificationProperties props) {
        SnsClientBuilder b = SnsClient.builder()
                .region(Region.of(props.getAws().getRegion()))
                .credentialsProvider(DefaultCredentialsProvider.builder().build());
        if (notBlank(props.getAws().getEndpoint())) b.endpointOverride(URI.create(props.getAws().getEndpoint()));
        return b.build();
    }

    @Bean
    @ConditionalOnProperty(name = PREFIX + "sms.provider", havingValue = "sns")
    public SnsSmsSender snsSmsSender(SnsClient sns, NotificationProperties props) {
        return new SnsSmsSender(sns, props.getSns());
    }

    // ------------------------------------------------------------------ push: Firebase Cloud Messaging HTTP v1

    @Bean
    @ConditionalOnProperty(name = PREFIX + "push.provider", havingValue = "fcm")
    public FcmPushSender fcmPushSender(NotificationProperties props, DeviceTokenRepository devices) throws Exception {
        NotificationProperties.Fcm cfg = props.getFcm();
        String json = cfg.getCredentialsJson();
        if (!notBlank(json) && notBlank(cfg.getCredentialsFile())) {
            json = Files.readString(Path.of(cfg.getCredentialsFile()), StandardCharsets.UTF_8);
        }
        require(json, "FCM_CREDENTIALS_JSON or FCM_CREDENTIALS_FILE (dm.notification.fcm.credentials-json / credentials-file)");
        require(cfg.getTokenKey(), "NOTIFY_PUSH_TOKEN_KEY (dm.notification.fcm.token-key)");
        // a plain client: never the platform's service-to-service one (it forwards the caller's Authorization header)
        RestClient http = RestClient.builder().requestFactory(factory(cfg.getConnectTimeout(), cfg.getReadTimeout())).build();
        FcmAccessTokens tokens = FcmAccessTokens.fromServiceAccountJson(json, http, Clock.systemUTC());
        String projectId = notBlank(cfg.getProjectId()) ? cfg.getProjectId() : tokens.projectId();
        require(projectId, "FCM_PROJECT_ID (dm.notification.fcm.project-id)");
        return new FcmPushSender(http, tokens, cfg.getApiBase(), projectId, devices, PushTokenCipher.fromBase64Key(cfg.getTokenKey()));
    }

    // ------------------------------------------------------------------ WhatsApp: Meta WhatsApp Cloud API

    @Bean
    @ConditionalOnProperty(name = PREFIX + "whatsapp.provider", havingValue = "whatsapp")
    public WhatsAppSender whatsAppSender(NotificationProperties props) {
        NotificationProperties.Whatsapp cfg = props.getWhatsapp();
        require(cfg.getToken(), "WHATSAPP_TOKEN (dm.notification.whatsapp.token)");
        require(cfg.getPhoneNumberId(), "WHATSAPP_PHONE_NUMBER_ID (dm.notification.whatsapp.phone-number-id)");
        RestClient http = RestClient.builder()
                .requestFactory(factory(cfg.getConnectTimeout(), cfg.getReadTimeout()))
                .baseUrl(cfg.getApiBase() + "/" + cfg.getApiVersion())
                .defaultHeader("Authorization", "Bearer " + cfg.getToken())
                .build();
        return new WhatsAppSender(http, cfg.getPhoneNumberId());
    }

    private static SimpleClientHttpRequestFactory factory(java.time.Duration connect, java.time.Duration read) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(connect);
        f.setReadTimeout(read);
        return f;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    private static void require(String value, String what) {
        if (!notBlank(value)) throw new IllegalStateException("Missing " + what + " for the selected notification provider");
    }
}
