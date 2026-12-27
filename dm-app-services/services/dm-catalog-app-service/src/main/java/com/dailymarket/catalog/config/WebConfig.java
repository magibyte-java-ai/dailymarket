package com.dailymarket.catalog.config;

import java.nio.file.Path;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ShallowEtagHeaderFilter;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@EnableConfigurationProperties({MediaProperties.class, CatalogProperties.class})
public class WebConfig implements WebMvcConfigurer {

    private final MediaProperties media;

    public WebConfig(MediaProperties media) {
        this.media = media;
    }

    /**
     * ETags for the public catalogue reads (Next.js SSR/SSG and the CDN revalidate with If-None-Match → 304).
     * Cache-Control is set by the controllers (see PublicCache).
     */
    @Bean
    public FilterRegistrationBean<ShallowEtagHeaderFilter> catalogEtagFilter() {
        FilterRegistrationBean<ShallowEtagHeaderFilter> reg = new FilterRegistrationBean<>(new ShallowEtagHeaderFilter());
        reg.addUrlPatterns("/categories", "/categories/*", "/products", "/products/*", "/search", "/search/*");
        reg.setName("catalogEtagFilter");
        return reg;
    }

    /** Dev only (local storage): serve uploaded files at /media/** so the returned URLs work. */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        if ("local".equalsIgnoreCase(media.storage())) {
            String location = Path.of(media.localDir()).toAbsolutePath().normalize().toUri().toString();
            registry.addResourceHandler("/media/**").addResourceLocations(location.endsWith("/") ? location : location + "/");
        }
    }
}
