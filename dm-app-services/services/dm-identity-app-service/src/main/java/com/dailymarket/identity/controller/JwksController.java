package com.dailymarket.identity.controller;

import com.dailymarket.identity.config.JwtConfiguration.SigningKey;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** GET /.well-known/jwks.json (public): the RS256 public key every service validates access tokens with. */
@RestController
public class JwksController {

    private final SigningKey key;

    public JwksController(SigningKey key) {
        this.key = key;
    }

    @GetMapping(value = "/.well-known/jwks.json", produces = "application/json")
    public ResponseEntity<Map<String, Object>> jwks() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
                .body(key.publicJwks().toJSONObject());
    }
}
