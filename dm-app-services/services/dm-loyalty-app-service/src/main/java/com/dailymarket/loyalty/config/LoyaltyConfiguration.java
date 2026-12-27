package com.dailymarket.loyalty.config;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(LoyaltyProperties.class)
public class LoyaltyConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
