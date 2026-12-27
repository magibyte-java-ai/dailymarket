package com.dailymarket.customer.service.export;

import java.time.Duration;
import java.time.OffsetDateTime;

/**
 * Where PDPA export files are written: local disk in dev ({@link LocalExportStorage}), S3 when EXPORT_STORAGE=s3
 * ({@link S3ExportStorage}). Keys look like {@code <customerId>/<requestId>.json}.
 */
public interface ExportStorage {

    /** The link the customer downloads from, valid until expiresAt. */
    record Stored(String url, OffsetDateTime expiresAt) {}

    Stored put(String key, byte[] json, Duration ttl);

    /** Removes one file (expired export). Missing files are ignored. */
    void delete(String key);

    /** Removes every file of a customer (account deletion). */
    void deleteCustomer(Long customerId);

    static String key(Long customerId, Long requestId) {
        return customerId + "/" + requestId + ".json";
    }
}
