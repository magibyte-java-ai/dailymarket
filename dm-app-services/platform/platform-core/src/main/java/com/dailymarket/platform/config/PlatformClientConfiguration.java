package com.dailymarket.platform.config;

import com.dailymarket.platform.client.ServiceClients;
import com.dailymarket.platform.security.SecurityProperties;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

@AutoConfiguration(after = RestClientAutoConfiguration.class)
@EnableConfigurationProperties({ServiceClients.Properties.class, SecurityProperties.class})
public class PlatformClientConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ServiceClients serviceClients(RestClient.Builder builder, ServiceClients.Properties props, SecurityProperties security) {
        return new ServiceClients(builder, props, security.getInternalToken());
    }
}
