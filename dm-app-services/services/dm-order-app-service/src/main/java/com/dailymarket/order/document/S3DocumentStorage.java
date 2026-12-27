package com.dailymarket.order.document;

import java.net.URI;
import java.time.Duration;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/**
 * S3 (AWS SDK v2): documents are private objects (SSE-S3); links are presigned GETs. Credentials come from the
 * default AWS provider chain (env AWS_ACCESS_KEY_ID / AWS_SECRET_ACCESS_KEY, web identity / IRSA in Kubernetes).
 */
public class S3DocumentStorage implements DocumentStorage, AutoCloseable {

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;
    private final String prefix;

    public S3DocumentStorage(DocumentProperties.S3 cfg) {
        if (cfg.bucket() == null || cfg.bucket().isBlank()) {
            throw new IllegalStateException("dm.order.documents.s3.bucket (DM_DOCUMENTS_S3_BUCKET) is not set");
        }
        Region region = Region.of(cfg.region() == null || cfg.region().isBlank() ? "ap-southeast-1" : cfg.region());
        S3Configuration conf = S3Configuration.builder().pathStyleAccessEnabled(cfg.pathStyle()).build();
        var client = S3Client.builder().region(region).serviceConfiguration(conf);
        var pre = S3Presigner.builder().region(region).serviceConfiguration(conf);
        if (cfg.endpoint() != null && !cfg.endpoint().isBlank()) {
            client.endpointOverride(URI.create(cfg.endpoint()));
            pre.endpointOverride(URI.create(cfg.endpoint()));
        }
        this.s3 = client.build();
        this.presigner = pre.build();
        this.bucket = cfg.bucket();
        this.prefix = cfg.prefix() == null ? "" : cfg.prefix().replaceAll("^/+|/+$", "") + (cfg.prefix().isBlank() ? "" : "/");
    }

    /** For tests. */
    S3DocumentStorage(S3Client s3, S3Presigner presigner, String bucket, String prefix) {
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = bucket;
        this.prefix = prefix;
    }

    @Override
    public void put(String key, byte[] content, String contentType) {
        s3.putObject(PutObjectRequest.builder().bucket(bucket).key(prefix + key).contentType(contentType)
                .serverSideEncryption("AES256").build(), RequestBody.fromBytes(content));
    }

    @Override
    public String url(String key, Duration ttl) {
        return presigner.presignGetObject(GetObjectPresignRequest.builder().signatureDuration(ttl)
                .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(prefix + key).build()).build()).url().toString();
    }

    @Override
    public void close() {
        s3.close();
        presigner.close();
    }
}
