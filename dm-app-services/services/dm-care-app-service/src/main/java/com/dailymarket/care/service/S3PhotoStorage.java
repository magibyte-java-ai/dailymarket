package com.dailymarket.care.service;

import com.dailymarket.care.config.S3StorageProperties;
import com.dailymarket.platform.error.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * Object storage (MEDIA_STORAGE=s3): PUT to MEDIA_S3_BUCKET under MEDIA_S3_PREFIX + folder/fileName, served from MEDIA_CDN_URL.
 * Created by {@link com.dailymarket.care.config.S3StorageConfiguration}. Objects are immutable (random names), so they are cached
 * for a year. Bucket policy / CloudFront OAC decide public readability; no ACL is set here.
 */
public class S3PhotoStorage implements PhotoStorage {

    private static final Logger log = LoggerFactory.getLogger(S3PhotoStorage.class);
    static final String CACHE_CONTROL = "public, max-age=31536000, immutable";

    private final S3Client s3;
    private final S3StorageProperties props;
    private final long maxBytes;

    public S3PhotoStorage(S3Client s3, S3StorageProperties props, long maxBytes) {
        if (S3StorageProperties.blank(props.bucket())) throw new IllegalStateException("MEDIA_STORAGE=s3 needs MEDIA_S3_BUCKET");
        this.s3 = s3;
        this.props = props;
        this.maxBytes = maxBytes;
    }

    String key(String folder, String fileName) {
        return props.keyPrefix() + folder + "/" + fileName;
    }

    @Override
    public String store(String folder, String fileName, String contentType, byte[] bytes) {
        PhotoStorage.checkName(folder, fileName);
        PhotoStorage.check(contentType, bytes, maxBytes);
        String key = key(folder, fileName);
        try {
            s3.putObject(PutObjectRequest.builder()
                    .bucket(props.bucket())
                    .key(key)
                    .contentType(contentType)
                    .contentLength((long) bytes.length)
                    .cacheControl(CACHE_CONTROL)
                    .build(), RequestBody.fromBytes(bytes));
        } catch (SdkException e) {
            log.warn("S3 upload of {} to bucket {} failed: {}", key, props.bucket(), e.getMessage());
            throw ApiException.unavailable("media storage");
        }
        return props.publicBaseUrl() + "/" + key;
    }
}
