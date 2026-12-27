package com.dailymarket.content.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

@Configuration
@EnableConfigurationProperties(ContentProperties.class)
public class WebConfig {

    /** ETags (If-None-Match → 304) on the public content reads; Cache-Control is set by the controller. */
    @Bean
    public FilterRegistrationBean<ShallowEtagHeaderFilter> contentEtagFilter() {
        FilterRegistrationBean<ShallowEtagHeaderFilter> reg = new FilterRegistrationBean<>(new ShallowEtagHeaderFilter());
        reg.addUrlPatterns("/banners", "/faq", "/pages/*");
        reg.setName("contentEtagFilter");
        return reg;
    }
}