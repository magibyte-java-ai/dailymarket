package com.dailymarket.order.einvoice;

import com.dailymarket.order.repository.EinvoiceRequestRepository;
import com.dailymarket.order.repository.OrderItemRepository;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.order.service.PiiCipher;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

/** MyInvois beans, only with {@code MYINVOIS_ENABLED=true} (then MYINVOIS_CLIENT_ID / _SECRET / SELLER_TIN are required). */
@Configuration
@EnableConfigurationProperties(MyInvoisProperties.class)
public class MyInvoisConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "dm.order.myinvois", name = "enabled", havingValue = "true")
    public EinvoiceGateway einvoiceGateway(RestClient.Builder builder, MyInvoisProperties props, Clock clock) {
        if (blank(props.clientId()) || blank(props.clientSecret()) || blank(props.sellerTin())) {
            throw new IllegalStateException("MYINVOIS_ENABLED=true needs MYINVOIS_CLIENT_ID, MYINVOIS_CLIENT_SECRET and MYINVOIS_SELLER_TIN");
        }
        return new MyInvoisClient(builder.clone(), props, clock);
    }

    @Bean
    @ConditionalOnProperty(prefix = "dm.order.myinvois", name = "enabled", havingValue = "true")
    public EinvoiceSubmissionJob einvoiceSubmissionJob(EinvoiceRequestRepository einvoices, OrderRepository orders,
                                                       OrderItemRepository items, EinvoiceGateway gateway, PiiCipher cipher,
                                                       MyInvoisProperties props, TransactionTemplate tx, Clock clock) {
        return new EinvoiceSubmissionJob(einvoices, orders, items, gateway, cipher, props, tx, clock);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
