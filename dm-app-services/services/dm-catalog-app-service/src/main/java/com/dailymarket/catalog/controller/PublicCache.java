package com.dailymarket.catalog.controller;

import com.dailymarket.catalog.client.Degraded;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;

/**
 * Public catalogue reads are cacheable by the CDN and by Next.js (SSR/SSG): {@code Cache-Control: public,
 * max-age=60, stale-while-revalidate=300}, varying by language. ETags come from ShallowEtagHeaderFilter.
 */
final class PublicCache {

    static final CacheControl POLICY = CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic()
            .staleWhileRevalidate(Duration.ofSeconds(300));

    private PublicCache() {}

    /**
     * {@link #POLICY}, or {@code no-store} when this request was answered with fallback data (another service was
     * down, see {@link Degraded}). Call it after building the body, since building it is what sets the mark.
     */
    static CacheControl policy() {
        return Degraded.isMarked() ? CacheControl.noStore() : POLICY;
    }

    static <T> ResponseEntity<T> ok(T body) {
        return ResponseEntity.ok().cacheControl(policy()).header(HttpHeaders.VARY, HttpHeaders.ACCEPT_LANGUAGE).body(body);
    }
}