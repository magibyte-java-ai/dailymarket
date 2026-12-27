package com.dailymarket.order.document;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code dm.order.documents.*}: where receipts and packing slips (PDF) are stored and how their links are signed.
 *
 * @param storage        local (dev: files under {@code localDir}, served by {@code GET /documents/**} with a signed,
 *                       expiring link) or s3 (presigned S3 GET URLs)
 * @param publicBaseUrl  local storage: the public base the links start with (the gateway's /v1)
 * @param signingKey     local storage: HMAC key of the links ({@code DM_DOCUMENTS_SIGNING_KEY})
 * @param urlTtlMinutes  how long a link works
 */
@ConfigurationProperties(prefix = "dm.order.documents")
public record DocumentProperties(String storage, String localDir, String publicBaseUrl, String signingKey,
                                 Integer urlTtlMinutes, S3 s3) {

    public DocumentProperties {
        if (storage == null || storage.isBlank()) storage = "local";
        if (localDir == null || localDir.isBlank()) localDir = System.getProperty("java.io.tmpdir") + "/dm-order-documents";
        if (publicBaseUrl == null || publicBaseUrl.isBlank()) publicBaseUrl = "http://localhost:8080/v1";
        if (urlTtlMinutes == null || urlTtlMinutes < 1) urlTtlMinutes = 60;
        if (s3 == null) s3 = new S3(null, null, null, false, null);
    }

    /** {@code endpoint}: only for S3-compatible stores (MinIO); {@code prefix}: key prefix inside the bucket. */
    public record S3(String bucket, String region, String endpoint, boolean pathStyle, String prefix) {}
}
