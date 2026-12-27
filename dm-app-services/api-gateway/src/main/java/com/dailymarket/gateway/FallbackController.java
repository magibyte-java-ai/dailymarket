package com.dailymarket.gateway;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Circuit-breaker fallback: a fast RFC 7807 503 instead of a hanging request when a service is down. */
@RestController
public class FallbackController {

    @RequestMapping("/fallback/{service}")
    public ResponseEntity<Map<String, Object>> fallback(@PathVariable String service) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .header("Retry-After", "5")
                .body(Map.of(
                        "type", "https://api.dailymarket.com.my/problems/service-unavailable",
                        "title", "Service temporarily unavailable",
                        "status", 503,
                        "detail", "Part of the system is temporarily unavailable. Please try again shortly.",
                        "code", "SERVICE_UNAVAILABLE",
                        "reason", "DEPENDENCY_UNAVAILABLE",
                        "service", service));
    }
}
