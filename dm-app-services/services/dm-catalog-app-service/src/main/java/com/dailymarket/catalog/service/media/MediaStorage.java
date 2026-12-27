package com.dailymarket.catalog.service.media;

/**
 * Where uploaded image bytes are stored. The metadata row (media_assets) is written by MediaService; this only
 * stores the bytes under a key such as {@code products/3f9c….webp}. Public URLs are {@code dm.media.public-base-url
 * + key} (the CDN in front of the bucket).
 *
 * <p>Implementations:
 * <ul>
 *   <li>{@link LocalDiskMediaStorage} ({@code dm.media.storage=local}, dev and docker-compose): files under
 *       {@code dm.media.local-dir}, served by this service at {@code /media/**}.</li>
 *   <li>{@link S3MediaStorage} ({@code dm.media.storage=s3}, staging/prod): AWS SDK v2 {@code putObject} /
 *       {@code deleteObject} on {@code dm.media.s3.bucket}; credentials from the default chain (IRSA).</li>
 * </ul>
 */
public interface MediaStorage {

    void put(String key, byte[] bytes, String contentType);

    void delete(String key);
}
