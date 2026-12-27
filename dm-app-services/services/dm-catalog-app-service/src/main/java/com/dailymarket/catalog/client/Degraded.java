package com.dailymarket.catalog.client;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Marks the current request as answered with fallback data (stock unknown, no ratings, no promotions) because
 * another service was slow or down. Such an answer must not be cached by browsers, Next.js or the CDN:
 * {@code PublicCache} switches it to {@code no-store}, so shoppers see the real values once the service is back.
 * The client calls run on the request thread, so a request attribute is enough. Outside a request it does nothing.
 */
public final class Degraded {

    private static final String ATTRIBUTE = Degraded.class.getName();

    private Degraded() {}

    public static void mark() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (attrs != null) attrs.setAttribute(ATTRIBUTE, Boolean.TRUE, RequestAttributes.SCOPE_REQUEST);
    }

    public static boolean isMarked() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        return attrs != null && Boolean.TRUE.equals(attrs.getAttribute(ATTRIBUTE, RequestAttributes.SCOPE_REQUEST));
    }
}
