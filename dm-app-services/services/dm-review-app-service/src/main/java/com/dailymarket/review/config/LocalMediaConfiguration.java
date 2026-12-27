package com.dailymarket.review.config;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** MEDIA_STORAGE=local (dev): serves the uploaded files at GET /media/** so the returned URLs work. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "dm.storage.type", havingValue = "local", matchIfMissing = true)
public class LocalMediaConfiguration implements WebMvcConfigurer {

    private final String localDir;

    public LocalMediaConfiguration(@Value("${dm.storage.local-dir:}") String localDir) {
        this.localDir = localDir;
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        Path root = Path.of(localDir == null || localDir.isBlank() ? System.getProperty("java.io.tmpdir") + "/dm-media" : localDir)
                .toAbsolutePath().normalize();
        String location = root.toUri().toString();
        registry.addResourceHandler("/media/**")
                .addResourceLocations(location.endsWith("/") ? location : location + "/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
    }
}
