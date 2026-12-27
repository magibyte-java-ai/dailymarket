package com.dailymarket.review.service;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.review.config.StorageProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Object storage on Amazon S3 (or MinIO / LocalStack via an endpoint override). Created by S3StorageConfiguration
 * when dm.storage.type = s3. Objects are immutable (random names), so they are cached for a year by the CDN.
 * Credentials come from the SDK's default provider chain (env, profile, web identity / IRSA, instance role).
 */
public class S3PhotoStorage implements PhotoStorage {

    static final String CACHE_CONTROL = "public, max-age=31536000, immutable";
    private static final Logger log = LoggerFactory.getLogger(S3PhotoStorage.class);

    private final S3Client s3;
    private final String bucket;
    private final String keyPrefix;
    private final String baseUrl;
    private final long maxBytes;

    public S3PhotoStorage(S3Client s3, StorageProperties props) {
        StorageProperties.S3 cfg = props.s3OrEmpty();
        if (cfg.bucket() == null || cfg.bucket().isBlank()) {
            throw new IllegalStateException("dm.storage.type=s3 needs dm.storage.s3.bucket (MEDIA_S3_BUCKET)");
        }
        this.s3 = s3;
        this.bucket = cfg.bucket().trim();
        this.keyPrefix = prefix(cfg.keyPrefix());
        this.baseUrl = baseUrl(props.publicBaseUrl(), cfg, this.bucket);
        this.maxBytes = props.maxBytesOrDefault();
    }

    /** "" or "media/" (no leading slash, one trailing slash). */
    static String prefix(String p) {
        if (p == null) return "";
        String s = p.trim().replaceAll("^/+", "").replaceAll("/+$", "");
        return s.isEmpty() ? "" : s + "/";
    }

    /** The CDN when set; else the bucket's own URL (path style on a custom endpoint, virtual-hosted on AWS). */
    static String baseUrl(String cdn, StorageProperties.S3 cfg, String bucket) {
        if (cdn != null && !cdn.isBlank()) return trimSlash(cdn.trim());
        if (cfg.endpoint() != null && !cfg.endpoint().isBlank()) return trimSlash(cfg.endpoint().trim()) + "/" + bucket;
        String region = cfg.region() == null || cfg.region().isBlank() ? "us-east-1" : cfg.region().trim();
        return "https://" + bucket + ".s3." + region + ".amazonaws.com";
    }

    private static String trimSlash(String s) {
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    String key(String folder, String fileName) {
        return keyPrefix + folder + "/" + fileName;
    }

    @Override
    public String store(String folder, String fileName, String contentType, byte[] bytes) {
        PhotoStorage.check(folder, fileName, contentType, bytes, maxBytes);
        String key = key(folder, fileName);
        try {
            s3.putObject(PutObjectRequest.builder()
                            .bucket(bucket)
                            .key(key)
                            .contentType(contentType)
                            .contentLength((long) bytes.length)
                            .cacheControl(CACHE_CONTROL)
                            .build(),
                    RequestBody.fromBytes(bytes));
        } catch (SdkException e) {
            log.error("S3 upload of {} to bucket {} failed: {}", key, bucket, e.getMessage());
            throw ApiException.unavailable("media storage");
        }
        return baseUrl + "/" + key;
    }
}
