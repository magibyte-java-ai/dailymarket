package com.dailymarket.review.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * dm.storage.*: where uploaded review photos go (env {@code MEDIA_STORAGE} = local | s3).
 * <ul>
 *   <li>local: files under {@code local-dir}, served by this service at {@code /media/**} (dev).</li>
 *   <li>s3: objects in {@code s3.bucket}; URLs are {@code public-base-url}/key (the CDN), else the bucket URL.</li>
 * </ul>
 */
@ConfigurationProperties(prefix = "dm.storage")
public record StorageProperties(String type, String localDir, String publicBaseUrl, Long maxBytes, S3 s3) {

    public static final long DEFAULT_MAX_BYTES = 5L * 1024 * 1024;

    public long maxBytesOrDefault() {
        return maxBytes == null ? DEFAULT_MAX_BYTES : maxBytes;
    }

    public S3 s3OrEmpty() {
        return s3 == null ? new S3(null, null, null, null, false) : s3;
    }

    /**
     * @param bucket          MEDIA_S3_BUCKET (required when type = s3)
     * @param region          MEDIA_S3_REGION (else the SDK's default region chain)
     * @param keyPrefix       MEDIA_S3_KEY_PREFIX, e.g. "media/" (optional)
     * @param endpoint        MEDIA_S3_ENDPOINT: override for MinIO / LocalStack (optional)
     * @param pathStyleAccess MEDIA_S3_PATH_STYLE: true for MinIO / LocalStack
     */
    public record S3(String bucket, String region, String keyPrefix, String endpoint, boolean pathStyleAccess) {}
}
