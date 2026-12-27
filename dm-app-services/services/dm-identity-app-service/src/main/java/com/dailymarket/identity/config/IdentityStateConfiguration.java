package com.dailymarket.identity.config;

import com.dailymarket.identity.service.AttemptLimiter;
import com.dailymarket.identity.service.InMemoryAttemptLimiter;
import com.dailymarket.identity.service.InMemoryOtpStore;
import com.dailymarket.identity.service.OtpStore;
import com.dailymarket.identity.service.RedisAttemptLimiter;
import com.dailymarket.identity.service.RedisOtpStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Where OTP codes and rate-limit counters live ({@code dm.identity.state-store}, env IDENTITY_STATE_STORE):
 * <ul>
 *   <li>{@code redis} (default, staging/prod): Redis at REDIS_HOST / REDIS_PORT / REDIS_PASSWORD, shared by every replica</li>
 *   <li>{@code auto} (dev profile): Redis when it answers PING at startup, otherwise in-memory with a warning</li>
 *   <li>{@code memory}: in-memory, single instance only (tests, local runs)</li>
 * </ul>
 */
@Configuration
public class IdentityStateConfiguration {

    private static final Logger log = LoggerFactory.getLogger(IdentityStateConfiguration.class);

    public enum Mode { REDIS, AUTO, MEMORY }

    /** Resolved once: true when Redis is used. */
    @Bean
    public StateBackend identityStateBackend(IdentityProperties props, ObjectProvider<RedisConnectionFactory> factory) {
        Mode mode = Mode.valueOf(props.getStateStore().trim().toUpperCase());
        boolean redis = switch (mode) {
            case REDIS -> {
                if (factory.getIfAvailable() == null) throw new IllegalStateException("dm.identity.state-store=redis needs a Redis connection");
                yield true;
            }
            case MEMORY -> false;
            case AUTO -> reachable(factory.getIfAvailable());
        };
        if (redis) {
            log.info("OTP codes and rate limits are stored in Redis");
        } else {
            log.warn("OTP codes and rate limits are kept in memory (single instance only). Set IDENTITY_STATE_STORE=redis with REDIS_HOST for several replicas.");
        }
        return new StateBackend(redis);
    }

    @Bean
    public OtpStore otpStore(StateBackend backend, IdentityProperties props, ObjectProvider<StringRedisTemplate> redis) {
        return backend.redis() ? new RedisOtpStore(redis.getObject(), props.getRedisKeyPrefix()) : new InMemoryOtpStore();
    }

    @Bean
    public AttemptLimiter attemptLimiter(StateBackend backend, IdentityProperties props, ObjectProvider<StringRedisTemplate> redis) {
        return backend.redis() ? new RedisAttemptLimiter(redis.getObject(), props.getRedisKeyPrefix()) : new InMemoryAttemptLimiter();
    }

    static boolean reachable(RedisConnectionFactory factory) {
        if (factory == null) return false;
        try (RedisConnection c = factory.getConnection()) {
            return "PONG".equalsIgnoreCase(c.ping());
        } catch (RuntimeException e) {
            log.warn("Redis is not reachable ({}): falling back to in-memory OTP and rate-limit state", e.getMessage());
            return false;
        }
    }

    public record StateBackend(boolean redis) {}
}
