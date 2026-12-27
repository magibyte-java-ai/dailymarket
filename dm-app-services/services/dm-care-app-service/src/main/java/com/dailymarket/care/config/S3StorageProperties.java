package com.dailymarket.care.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * dm.storage.s3.* (MEDIA_STORAGE=s3). Credentials come from the AWS default provider chain (env, profile, IRSA / instance role),
 * never from configuration.
 *
 * @param bucket    MEDIA_S3_BUCKET (required)
 * @param region    MEDIA_S3_REGION (e.g. ap-southeast-1)
 * @param cdnUrl    MEDIA_CDN_URL: public base URL of the objects (CloudFront); blank = the bucket's S3 URL
 * @param prefix    MEDIA_S3_PREFIX: optional key prefix, e.g. "care/"
 * @param endpoint  MEDIA_S3_ENDPOINT: optional endpoint override (MinIO, LocalStack); turns on path-style access
 */
@ConfigurationProperties(prefix = "dm.storage.s3")
public record S3StorageProperties(String bucket, String region, String cdnUrl, String prefix, String endpoint) {

    public static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    /** "" or a prefix without a leading slash and with exactly one trailing slash. */
    public String keyPrefix() {
        if (blank(prefix)) return "";
        String p = prefix.trim();
        while (p.startsWith("/")) p = p.substring(1);
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p.isEmpty() ? "" : p + "/";
    }

    /** Public URL base for stored keys, without a trailing slash. */
    public String publicBaseUrl() {
        String base;
        if (!blank(cdnUrl)) base = cdnUrl.trim();
        else if (!blank(endpoint)) base = endpoint.trim().replaceAll("/+$", "") + "/" + bucket;
        else base = "https://" + bucket + ".s3." + region + ".amazonaws.com";
        return base.replaceAll("/+$", "");
    }
}
