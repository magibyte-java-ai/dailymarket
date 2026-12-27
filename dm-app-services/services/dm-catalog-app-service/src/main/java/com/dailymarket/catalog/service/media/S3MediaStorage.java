package com.dailymarket.catalog.service.media;

import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Staging / production storage ({@code dm.media.storage=s3}): image bytes go to an S3 bucket under their key
 * ({@code products/3f9c….webp}); shoppers load them through the CDN at {@code dm.media.public-base-url + key}.
 * Keys are random UUIDs, so objects never change: they are cached for a year. Credentials come from the AWS
 * default chain (the pod's IAM role / IRSA in Kubernetes), never from config. Content type and size were already
 * checked by MediaService.
 */
public class S3MediaStorage implements MediaStorage {

    static final String CACHE_CONTROL = "public, max-age=31536000, immutable";

    private final S3Client s3;
    private final String bucket;

    public S3MediaStorage(S3Client s3, String bucket) {
        if (bucket == null || bucket.isBlank()) throw new IllegalStateException("dm.media.s3.bucket (MEDIA_S3_BUCKET) is required with dm.media.storage=s3");
        this.s3 = s3;
        this.bucket = bucket;
    }

    @Override
    public void put(String key, byte[] bytes, String contentType) {
        s3.putObject(PutObjectRequest.builder()
                        .bucket(bucket)
                        .key(key)
                        .contentType(contentType)
                        .contentLength((long) bytes.length)
                        .cacheControl(CACHE_CONTROL)
                        .build(),
                RequestBody.fromBytes(bytes));
    }

    @Override
    public void delete(String key) {
        s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(key).build());
    }

    public String bucket() {
        return bucket;
    }
}
