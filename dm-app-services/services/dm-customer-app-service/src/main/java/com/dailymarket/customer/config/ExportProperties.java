package com.dailymarket.customer.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code dm.customer.export.*}: the PDPA data-export worker and where its files go.
 *
 * @param workerEnabled  run the @Scheduled worker in this instance (EXPORT_WORKER_ENABLED)
 * @param pollInterval   delay between worker runs (EXPORT_POLL_INTERVAL); read by the @Scheduled annotation
 * @param batchSize      requests picked up per run
 * @param urlTtl         how long the download link (and the file) stays valid (EXPORT_URL_TTL, S3 presign max 7 days)
 * @param staleAfter     a 'running' request older than this is picked up again (crashed worker)
 * @param allowPartial   true: write the file even if order/loyalty/identity data is unavailable (listed under
 *                       "unavailable"); false: mark the request failed so a new one is made (EXPORT_ALLOW_PARTIAL)
 * @param storage        local | s3 (EXPORT_STORAGE)
 * @param local          local-disk storage (dev)
 * @param s3             S3 storage
 */
@ConfigurationProperties(prefix = "dm.customer.export")
public record ExportProperties(
        @DefaultValue("true") boolean workerEnabled,
        @DefaultValue("PT10S") Duration pollInterval,
        @DefaultValue("5") int batchSize,
        @DefaultValue("PT24H") Duration urlTtl,
        @DefaultValue("PT15M") Duration staleAfter,
        @DefaultValue("false") boolean allowPartial,
        @DefaultValue("local") String storage,
        @DefaultValue Local local,
        @DefaultValue S3 s3) {

    /**
     * @param dir           directory for the files (EXPORT_LOCAL_DIR; default java.io.tmpdir/dm-exports)
     * @param publicBaseUrl base the browser reaches dm-customer-app-service on, e.g. the gateway's http://localhost:8080/v1
     *                      (EXPORT_PUBLIC_BASE_URL); links are {base}/me/export/download?key=&amp;exp=&amp;sig=
     * @param signingKey    HMAC key for those links (EXPORT_SIGNING_KEY); random per start when unset (dev)
     */
    public record Local(String dir, @DefaultValue("http://localhost:8080/v1") String publicBaseUrl, String signingKey) {}

    /**
     * Credentials come from the AWS default chain (AWS_ACCESS_KEY_ID/AWS_SECRET_ACCESS_KEY, web identity, instance
     * role); nothing is configured here.
     *
     * @param bucket    EXPORT_S3_BUCKET
     * @param region    EXPORT_S3_REGION (default ap-southeast-1)
     * @param prefix    key prefix (EXPORT_S3_PREFIX, default "exports/")
     * @param endpoint  optional endpoint override, e.g. MinIO/LocalStack (EXPORT_S3_ENDPOINT)
     * @param pathStyle path-style access (EXPORT_S3_PATH_STYLE), needed by most S3-compatible stores
     */
    public record S3(String bucket, @DefaultValue("ap-southeast-1") String region, @DefaultValue("exports/") String prefix,
                     String endpoint, @DefaultValue("false") boolean pathStyle) {}
}
