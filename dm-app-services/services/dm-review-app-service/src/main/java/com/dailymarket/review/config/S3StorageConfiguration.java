package com.dailymarket.review.config;

import com.dailymarket.review.service.PhotoStorage;
import com.dailymarket.review.service.S3PhotoStorage;
import java.net.URI;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

/** MEDIA_STORAGE=s3: an S3Client (default credentials chain; no secrets in configuration) and the S3 photo storage. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "dm.storage.type", havingValue = "s3")
public class S3StorageConfiguration {

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public S3Client mediaS3Client(StorageProperties props) {
        StorageProperties.S3 cfg = props.s3OrEmpty();
        S3ClientBuilder b = S3Client.builder().credentialsProvider(DefaultCredentialsProvider.builder().build());
        if (cfg.region() != null && !cfg.region().isBlank()) b.region(Region.of(cfg.region().trim()));
        if (cfg.endpoint() != null && !cfg.endpoint().isBlank()) b.endpointOverride(URI.create(cfg.endpoint().trim()));
        if (cfg.pathStyleAccess()) b.forcePathStyle(true);
        return b.build();
    }

    @Bean
    public PhotoStorage s3PhotoStorage(S3Client mediaS3Client, StorageProperties props) {
        return new S3PhotoStorage(mediaS3Client, props);
    }
}
