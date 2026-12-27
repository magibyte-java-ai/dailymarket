package com.dailymarket.catalog.config;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * {@code dm.media.*}: where uploaded photos go and how their public URLs are built.
 *
 * <pre>
 * dm:
 *   media:
 *     storage: local                 # local (dev) | s3 (staging/prod: S3MediaStorage)
 *     local-dir: ./var/media         # local only
 *     public-base-url: https://cdn.dailymarket.com.my/
 *     max-size: 5MB                  # also enforced by media_assets.size_bytes CHECK
 *     s3:
 *       bucket: dm-media-prod
 *       region: ap-southeast-1
 * </pre>
 */
@ConfigurationProperties(prefix = "dm.media")
public record MediaProperties(
        @DefaultValue("local") String storage,
        @DefaultValue("./var/media") String localDir,
        @DefaultValue("https://cdn.dailymarket.com.my/") String publicBaseUrl,
        @DefaultValue("5MB") DataSize maxSize,
        S3 s3) {

    public static final Set<String> CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    /** {@code endpoint}: optional override (MinIO / LocalStack), path-style addressing. */
    public record S3(String bucket, String region, String endpoint) {}

    /** A storage key ("products/x.webp") or an absolute URL → absolute URL. */
    public String url(String keyOrUrl) {
        if (keyOrUrl == null || keyOrUrl.isBlank()) return null;
        if (keyOrUrl.startsWith("http://") || keyOrUrl.startsWith("https://")) return keyOrUrl;
        String base = publicBaseUrl.endsWith("/") ? publicBaseUrl : publicBaseUrl + "/";
        return base + (keyOrUrl.startsWith("/") ? keyOrUrl.substring(1) : keyOrUrl);
    }

    /** The inverse of {@link #url}: strips the public base URL, leaving the storage key. */
    public String key(String urlOrKey) {
        if (urlOrKey == null) return null;
        String base = publicBaseUrl.endsWith("/") ? publicBaseUrl : publicBaseUrl + "/";
        if (urlOrKey.startsWith(base)) return urlOrKey.substring(base.length());
        if (urlOrKey.startsWith("https://cdn.dailymarket.com.my/")) return urlOrKey.substring("https://cdn.dailymarket.com.my/".length());
        return urlOrKey.startsWith("/") ? urlOrKey.substring(1) : urlOrKey;
    }
}
