package com.dailymarket.order.client;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.web.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.HttpClientErrorException;

/**
 * Failure translation shared by the client adapters (used from their Resilience4j fallbacks, i.e. after the
 * retries and with the circuit breaker's verdict): a downstream 4xx is the caller's problem and passes through
 * (the platform renders the downstream problem); anything else - timeout, 5xx, open circuit - becomes
 * 503 DEPENDENCY_UNAVAILABLE. Write paths never fake a success.
 */
final class Downstream {

    private static final Logger log = LoggerFactory.getLogger(Downstream.class);

    private Downstream() {}

    static RuntimeException fail(String dependency, Throwable t) {
        if (t instanceof ApiException api) return api;
        if (t instanceof HttpClientErrorException http) return http;
        log.warn("{} unavailable: {}", dependency, t.toString());
        return ApiException.unavailable(dependency);
    }

    static <T> T data(ApiResponse<T> res, String dependency) {
        if (res == null || res.data() == null) throw ApiException.unavailable(dependency);
        return res.data();
    }
}
