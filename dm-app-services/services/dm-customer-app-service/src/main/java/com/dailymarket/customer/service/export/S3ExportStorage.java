package com.dailymarket.customer.service.export;

import com.dailymarket.customer.config.ExportProperties;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.Delete;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ObjectIdentifier;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/**
 * EXPORT_STORAGE=s3: private bucket, SSE-S3 encryption, and a presigned GET as the download link (valid for
 * EXPORT_URL_TTL, at most 7 days). Credentials come from the AWS default provider chain (env, web identity, instance
 * role); none are configured or committed. Put a lifecycle rule on the prefix as a safety net for files whose
 * expiry clean-up was missed.
 */
public class S3ExportStorage implements ExportStorage {

    private static final Logger log = LoggerFactory.getLogger(S3ExportStorage.class);
    static final Duration MAX_PRESIGN = Duration.ofDays(7);

    private final S3Client s3;
    private final S3Presigner presigner;
    private final String bucket;
    private final String prefix;
    private final Clock clock;

    public S3ExportStorage(S3Client s3, S3Presigner presigner, ExportProperties.S3 cfg, Clock clock) {
        if (cfg.bucket() == null || cfg.bucket().isBlank()) {
            throw new IllegalStateException("EXPORT_STORAGE=s3 needs EXPORT_S3_BUCKET");
        }
        this.s3 = s3;
        this.presigner = presigner;
        this.bucket = cfg.bucket();
        String p = cfg.prefix() == null ? "" : cfg.prefix();
        this.prefix = p.isEmpty() || p.endsWith("/") ? p : p + "/";
        this.clock = clock;
        log.info("PDPA export files are stored in s3://{}/{}", bucket, prefix);
    }

    /** Builds the SDK clients from config (region, optional endpoint override and path-style access). */
    public static S3ExportStorage create(ExportProperties.S3 cfg, Clock clock) {
        Region region = Region.of(cfg.region());
        S3Configuration s3cfg = S3Configuration.builder().pathStyleAccessEnabled(cfg.pathStyle()).build();
        var client = S3Client.builder().region(region).serviceConfiguration(s3cfg);
        var presigner = S3Presigner.builder().region(region).serviceConfiguration(s3cfg);
        if (cfg.endpoint() != null && !cfg.endpoint().isBlank()) {
            client.endpointOverride(URI.create(cfg.endpoint()));
            presigner.endpointOverride(URI.create(cfg.endpoint()));
        }
        return new S3ExportStorage(client.build(), presigner.build(), cfg, clock);
    }

    @Override
    public Stored put(String key, byte[] json, Duration ttl) {
        String objectKey = prefix + key;
        s3.putObject(PutObjectRequest.builder()
                        .bucket(bucket).key(objectKey)
                        .contentType("application/json")
                        .contentDisposition("attachment; filename=\"dailymarket-data-export.json\"")
                        .cacheControl("no-store")
                        .serverSideEncryption(ServerSideEncryption.AES256)
                        .build(),
                RequestBody.fromBytes(json));
        Duration valid = ttl.compareTo(MAX_PRESIGN) > 0 ? MAX_PRESIGN : ttl;
        var presigned = presigner.presignGetObject(GetObjectPresignRequest.builder()
                .signatureDuration(valid)
                .getObjectRequest(g -> g.bucket(bucket).key(objectKey))
                .build());
        return new Stored(presigned.url().toString(), OffsetDateTime.ofInstant(clock.instant().plus(valid), ZoneOffset.UTC));
    }

    @Override
    public void delete(String key) {
        s3.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(prefix + key).build());
    }

    @Override
    public void deleteCustomer(Long customerId) {
        String customerPrefix = prefix + customerId + "/";
        for (var page : s3.listObjectsV2Paginator(ListObjectsV2Request.builder().bucket(bucket).prefix(customerPrefix).build())) {
            List<ObjectIdentifier> ids = page.contents().stream().map(o -> ObjectIdentifier.builder().key(o.key()).build()).toList();
            if (!ids.isEmpty()) {
                s3.deleteObjects(DeleteObjectsRequest.builder().bucket(bucket).delete(Delete.builder().objects(ids).build()).build());
            }
        }
    }
}
