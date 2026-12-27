package com.dailymarket.care.config;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({StorageProperties.class, CareProperties.class})
public class CareConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}