package com.dailymarket.care.config;

import com.dailymarket.care.service.LocalPhotoStorage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** MEDIA_STORAGE=local: serve stored photos at GET /media/** (public path) so the dev URLs open. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "dm.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalMediaConfiguration {

    @Bean
    public WebMvcConfigurer localMediaHandler(LocalPhotoStorage storage) {
        return new WebMvcConfigurer() {
            @Override
            public void addResourceHandlers(ResourceHandlerRegistry registry) {
                registry.addResourceHandler("/media/**").addResourceLocations(storage.location());
            }
        };
    }
}
