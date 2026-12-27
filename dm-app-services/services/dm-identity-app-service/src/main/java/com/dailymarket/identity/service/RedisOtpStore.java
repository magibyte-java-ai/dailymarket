package com.dailymarket.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * OTP codes in Redis so every identity replica sees the same code and attempt count.
 * Key {@code <prefix>otp:<phone>} is a hash {h (base64 sha256), s (sent epoch ms), e (expiry epoch ms), a (attempts)}
 * that expires with the code.
 */
public class RedisOtpStore implements OtpStore {

    /** HINCRBY only when the code still exists (a missing key must not be re-created without a TTL). */
    static final RedisScript<Long> FAILED_ATTEMPT = new DefaultRedisScript<>(
            "if redis.call('EXISTS', KEYS[1]) == 1 then return redis.call('HINCRBY', KEYS[1], 'a', 1) else return -1 end",
            Long.class);

    private final StringRedisTemplate redis;
    private final String prefix;
    private final Clock clock;

    public RedisOtpStore(StringRedisTemplate redis, String prefix) {
        this(redis, prefix, Clock.systemUTC());
    }

    RedisOtpStore(StringRedisTemplate redis, String prefix, Clock clock) {
        this.redis = redis;
        this.prefix = prefix;
        this.clock = clock;
    }

    String key(String phone) {
        return prefix + "otp:" + phone;
    }

    @Override
    public void put(String phone, byte[] codeHash, Instant expiresAt) {
        Instant now = clock.instant();
        String key = key(phone);
        redis.delete(key);
        redis.opsForHash().putAll(key, Map.of(
                "h", Base64.getEncoder().encodeToString(codeHash),
                "s", String.valueOf(now.toEpochMilli()),
                "e", String.valueOf(expiresAt.toEpochMilli()),
                "a", "0"));
        Duration ttl = Duration.between(now, expiresAt);
        redis.expire(key, ttl.isNegative() || ttl.isZero() ? Duration.ofSeconds(1) : ttl);
    }

    @Override
    public Optional<Pending> get(String phone) {
        Map<Object, Object> h = redis.opsForHash().entries(key(phone));
        if (h == null || h.isEmpty() || h.get("h") == null) return Optional.empty();
        try {
            Instant expires = Instant.ofEpochMilli(Long.parseLong(String.valueOf(h.get("e"))));
            if (expires.isBefore(clock.instant())) return Optional.empty();
            return Optional.of(new Pending(
                    Base64.getDecoder().decode(String.valueOf(h.get("h"))),
                    Instant.ofEpochMilli(Long.parseLong(String.valueOf(h.get("s")))),
                    expires,
                    Integer.parseInt(String.valueOf(h.getOrDefault("a", "0")))));
        } catch (IllegalArgumentException e) {
            remove(phone);   // corrupt entry: treat as no code
            return Optional.empty();
        }
    }

    @Override
    public int failedAttempt(String phone) {
        Long n = redis.execute(FAILED_ATTEMPT, List.of(key(phone)));
        return n == null || n < 0 ? Integer.MAX_VALUE : n.intValue();
    }

    @Override
    public void remove(String phone) {
        redis.delete(key(phone));
    }
}
