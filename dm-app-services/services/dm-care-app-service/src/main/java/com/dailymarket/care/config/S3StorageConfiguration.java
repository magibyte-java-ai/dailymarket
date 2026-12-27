package com.dailymarket.care.config;

import com.dailymarket.care.service.S3PhotoStorage;
import java.net.URI;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

/** MEDIA_STORAGE=s3: an S3 client (default credentials chain, optional endpoint override) and the S3 photo storage. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "dm.storage.type", havingValue = "s3")
@EnableConfigurationProperties(S3StorageProperties.class)
public class S3StorageConfiguration {

    @Bean(destroyMethod = "close")
    public S3Client mediaS3Client(S3StorageProperties props) {
        if (S3StorageProperties.blank(props.region())) throw new IllegalStateException("MEDIA_STORAGE=s3 needs MEDIA_S3_REGION");
        S3ClientBuilder b = S3Client.builder()
                .region(Region.of(props.region().trim()))
                .credentialsProvider(DefaultCredentialsProvider.builder().build());
        if (!S3StorageProperties.blank(props.endpoint())) {
            b.endpointOverride(URI.create(props.endpoint().trim())).forcePathStyle(true);   // MinIO / LocalStack
        }
        return b.build();
    }

    @Bean
    public S3PhotoStorage s3PhotoStorage(S3Client mediaS3Client, S3StorageProperties props, StorageProperties storage) {
        return new S3PhotoStorage(mediaS3Client, props, storage.maxBytesOrDefault());
    }
}
