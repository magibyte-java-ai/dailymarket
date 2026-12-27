package com.dailymarket.customer.config;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(CustomerProperties.class)
public class CustomerConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
