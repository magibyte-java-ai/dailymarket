package com.dailymarket.catalog.config;

import com.dailymarket.catalog.service.media.LocalDiskMediaStorage;
import com.dailymarket.catalog.service.media.S3MediaStorage;
import java.net.URI;
import java.nio.file.Path;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

/**
 * Picks the MediaStorage adapter from {@code dm.media.storage} (env MEDIA_STORAGE):
 * <ul>
 *   <li>{@code local} (default, dev): files under {@code dm.media.local-dir}, served at /media/**.</li>
 *   <li>{@code s3}: bucket {@code dm.media.s3.bucket} (MEDIA_S3_BUCKET) in {@code dm.media.s3.region}
 *       (MEDIA_S3_REGION); optional {@code dm.media.s3.endpoint} (MEDIA_S3_ENDPOINT, e.g. MinIO/LocalStack, path-style).
 *       Public URLs use {@code dm.media.public-base-url} (MEDIA_PUBLIC_BASE_URL, the CDN).</li>
 * </ul>
 */
@Configuration
public class MediaStorageConfig {

    @Bean
    @ConditionalOnProperty(name = "dm.media.storage", havingValue = "local", matchIfMissing = true)
    public LocalDiskMediaStorage localDiskMediaStorage(MediaProperties media) {
        return new LocalDiskMediaStorage(Path.of(media.localDir()));
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "dm.media.storage", havingValue = "s3")
    public S3Client mediaS3Client(MediaProperties media) {
        return s3Client(media.s3());
    }

    @Bean
    @ConditionalOnProperty(name = "dm.media.storage", havingValue = "s3")
    public S3MediaStorage s3MediaStorage(S3Client mediaS3Client, MediaProperties media) {
        return new S3MediaStorage(mediaS3Client, media.s3() == null ? null : media.s3().bucket());
    }

    static S3Client s3Client(MediaProperties.S3 cfg) {
        S3ClientBuilder b = S3Client.builder();
        if (cfg != null && cfg.region() != null && !cfg.region().isBlank()) b.region(Region.of(cfg.region()));
        if (cfg != null && cfg.endpoint() != null && !cfg.endpoint().isBlank()) {
            b.endpointOverride(URI.create(cfg.endpoint())).forcePathStyle(true);
        }
        return b.build();
    }
}
