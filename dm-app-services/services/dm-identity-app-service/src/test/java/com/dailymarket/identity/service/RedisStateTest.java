package com.dailymarket.identity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Redis-backed OTP store and limiter against a mocked StringRedisTemplate (no Redis needed). */
class RedisStateTest {

    StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    HashOperations<String, Object, Object> hash = mock(HashOperations.class);
    Instant now = Instant.parse("2026-12-20T10:00:00Z");
    Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    @Test
    void otpPutStoresHashWithTtl() {
        when(redis.opsForHash()).thenReturn(hash);
        RedisOtpStore store = new RedisOtpStore(redis, "dm:identity:", clock);

        store.put("+60102486720", new byte[] {1, 2, 3}, now.plusSeconds(300));

        verify(redis).delete("dm:identity:otp:+60102486720");
        verify(hash).putAll(eq("dm:identity:otp:+60102486720"), eq(Map.of(
                "h", Base64.getEncoder().encodeToString(new byte[] {1, 2, 3}),
                "s", String.valueOf(now.toEpochMilli()),
                "e", String.valueOf(now.plusSeconds(300).toEpochMilli()),
                "a", "0")));
        verify(redis).expire("dm:identity:otp:+60102486720", Duration.ofSeconds(300));
    }

    @Test
    void otpGetReadsAndExpires() {
        when(redis.opsForHash()).thenReturn(hash);
        RedisOtpStore store = new RedisOtpStore(redis, "p:", clock);
        when(hash.entries("p:otp:+601")).thenReturn(Map.of("h", Base64.getEncoder().encodeToString(new byte[] {9}),
                "s", String.valueOf(now.minusSeconds(10).toEpochMilli()), "e", String.valueOf(now.plusSeconds(60).toEpochMilli()), "a", "2"));
        var p = store.get("+601").orElseThrow();
        assertThat(p.codeHash()).containsExactly(9);
        assertThat(p.attempts()).isEqualTo(2);
        assertThat(p.sentAt()).isEqualTo(now.minusSeconds(10));

        when(hash.entries("p:otp:+602")).thenReturn(Map.of("h", "AA==", "s", "0", "e", String.valueOf(now.minusSeconds(1).toEpochMilli()), "a", "0"));
        assertThat(store.get("+602")).isEmpty();
        when(hash.entries("p:otp:+603")).thenReturn(Map.of());
        assertThat(store.get("+603")).isEmpty();
    }

    @Test
    void otpFailedAttemptUsesScript() {
        RedisOtpStore store = new RedisOtpStore(redis, "p:", clock);
        when(redis.execute(eq(RedisOtpStore.FAILED_ATTEMPT), eq(List.of("p:otp:+601")))).thenReturn(3L);
        assertThat(store.failedAttempt("+601")).isEqualTo(3);
        when(redis.execute(eq(RedisOtpStore.FAILED_ATTEMPT), eq(List.of("p:otp:+602")))).thenReturn(-1L);
        assertThat(store.failedAttempt("+602")).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void limiterHitPassesWindowMaxAndLockout() {
        RedisAttemptLimiter limiter = new RedisAttemptLimiter(redis, "p:");
        when(redis.execute(eq(RedisAttemptLimiter.HIT), eq(List.of("p:rl:login:a@b.co:n", "p:rl:login:a@b.co:lock")),
                eq("900000"), eq("5"), eq("60000"))).thenReturn(4L);
        assertThat(limiter.hit("login:a@b.co", 5, Duration.ofMinutes(15), Duration.ofMinutes(1))).isEqualTo(4);
    }

    @Test
    void limiterLockedForReadsTheLockTtl() {
        RedisAttemptLimiter limiter = new RedisAttemptLimiter(redis, "p:");
        when(redis.getExpire("p:rl:k:lock", TimeUnit.MILLISECONDS)).thenReturn(90_000L);
        assertThat(limiter.lockedFor("k")).contains(Duration.ofSeconds(90));
        when(redis.getExpire("p:rl:other:lock", TimeUnit.MILLISECONDS)).thenReturn(-2L);
        assertThat(limiter.lockedFor("other")).isEmpty();
    }

    @Test
    void limiterResetDeletesBothKeys() {
        new RedisAttemptLimiter(redis, "p:").reset("k");
        verify(redis).delete(List.of("p:rl:k:n", "p:rl:k:lock"));
    }

    @Test
    void inMemoryLimiterLocksAtMax() {
        InMemoryAttemptLimiter limiter = new InMemoryAttemptLimiter(clock);
        limiter.hit("k", 2, Duration.ofMinutes(1), Duration.ofMinutes(5));
        assertThat(limiter.lockedFor("k")).isEmpty();
        limiter.hit("k", 2, Duration.ofMinutes(1), Duration.ofMinutes(5));
        assertThat(limiter.lockedFor("k")).contains(Duration.ofMinutes(5));
    }
}
