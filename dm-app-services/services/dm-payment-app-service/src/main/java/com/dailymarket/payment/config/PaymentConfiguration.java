package com.dailymarket.payment.config;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(Ipay88Properties.class)
public class PaymentConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
