package com.dailymarket.platform.client;

import com.dailymarket.platform.security.InternalTokenFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Builds {@link RestClient}s for synchronous calls to other services (Twelve-Factor: URLs come from config,
 * {@code dm.clients.<name>.url}). Each client:
 * <ul>
 *   <li>is built from Spring Boot's RestClient.Builder, so calls are traced (traceparent) and timed;</li>
 *   <li>forwards the caller's {@code Authorization}, {@code Accept-Language} and {@code X-Cart-Id} headers;</li>
 *   <li>sends {@code X-Internal-Token} for /internal/** endpoints.</li>
 * </ul>
 * Timeouts come from {@code spring.http.client.*}. Wrap calls in Resilience4j:
 * <pre>
 * &#64;CircuitBreaker(name = "pricing") &#64;Retry(name = "pricing")
 * public Quote quote(QuoteRequest r) { return pricing.post().uri("/internal/quotes").body(r).retrieve().body(Quote.class); }
 * </pre>
 */
public class ServiceClients {

    private final RestClient.Builder builder;
    private final Properties props;
    private final String internalToken;

    public ServiceClients(RestClient.Builder builder, Properties props, String internalToken) {
        this.builder = builder;
        this.props = props;
        this.internalToken = internalToken;
    }

    public RestClient forService(String name) {
        Properties.Client cfg = props.getClients().get(name);
        if (cfg == null || cfg.getUrl() == null) {
            throw new IllegalStateException("Missing config dm.clients." + name + ".url");
        }
        return builder.clone()
                .baseUrl(cfg.getUrl())
                .requestInterceptor((request, body, execution) -> {
                    HttpServletRequest incoming = currentRequest();
                    if (incoming != null) {
                        copy(incoming, request.getHeaders(), HttpHeaders.AUTHORIZATION);
                        copy(incoming, request.getHeaders(), HttpHeaders.ACCEPT_LANGUAGE);
                        copy(incoming, request.getHeaders(), "X-Cart-Id");
                    }
                    if (internalToken != null && !internalToken.isBlank()) {
                        request.getHeaders().set(InternalTokenFilter.HEADER, internalToken);
                    }
                    return execution.execute(request, body);
                })
                .build();
    }

    private static void copy(HttpServletRequest from, HttpHeaders to, String header) {
        String value = from.getHeader(header);
        if (value != null && !to.containsKey(header)) to.set(header, value);
    }

    private static HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a ? a.getRequest() : null;
    }

    /** {@code dm.clients.<name>.url}. */
    @ConfigurationProperties(prefix = "dm")
    public static class Properties {
        private Map<String, Client> clients = new HashMap<>();

        public Map<String, Client> getClients() {
            return clients;
        }

        public void setClients(Map<String, Client> clients) {
            this.clients = clients;
        }

        public static class Client {
            private String url;

            public String getUrl() {
                return url;
            }

            public void setUrl(String url) {
                this.url = url;
            }
        }
    }
}
