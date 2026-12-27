package com.dailymarket.order.document;

import java.time.Duration;

/** Where generated documents live. Keys look like {@code receipts/DM-12345678.pdf}. */
public interface DocumentStorage {

    /** Stores (or replaces) the document. */
    void put(String key, byte[] content, String contentType);

    /** A link the browser can open without our token, valid for {@code ttl}. */
    String url(String key, Duration ttl);
}
