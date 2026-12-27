package com.dailymarket.identity.service;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Fixed-window counters in Redis, shared by every replica: {@code <prefix>rl:<key>:n} (INCR, expires with the window)
 * and {@code <prefix>rl:<key>:lock} (set with the lockout TTL once the count reaches the limit). One Lua call per hit
 * keeps INCR, the first EXPIRE and the lock atomic.
 */
public class RedisAttemptLimiter implements AttemptLimiter {

    /** KEYS[1]=counter, KEYS[2]=lock; ARGV[1]=window ms, ARGV[2]=max, ARGV[3]=lockout ms. Returns the count. */
    static final RedisScript<Long> HIT = new DefaultRedisScript<>("""
            local c = redis.call('INCR', KEYS[1])
            if c == 1 or redis.call('PTTL', KEYS[1]) < 0 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end
            if c >= tonumber(ARGV[2]) then redis.call('SET', KEYS[2], '1', 'PX', ARGV[3]) end
            return c
            """, Long.class);

    private final StringRedisTemplate redis;
    private final String prefix;

    public RedisAttemptLimiter(StringRedisTemplate redis, String prefix) {
        this.redis = redis;
        this.prefix = prefix;
    }

    String counterKey(String key) {
        return prefix + "rl:" + key + ":n";
    }

    String lockKey(String key) {
        return prefix + "rl:" + key + ":lock";
    }

    @Override
    public Optional<Duration> lockedFor(String key) {
        Long ms = redis.getExpire(lockKey(key), java.util.concurrent.TimeUnit.MILLISECONDS);
        // -2: no key, -1: no TTL (never written that way, treat as not locked)
        return ms == null || ms <= 0 ? Optional.empty() : Optional.of(Duration.ofMillis(ms));
    }

    @Override
    public int hit(String key, int max, Duration window, Duration lockFor) {
        Long n = redis.execute(HIT, List.of(counterKey(key), lockKey(key)),
                String.valueOf(Math.max(1, window.toMillis())), String.valueOf(max), String.valueOf(Math.max(1, lockFor.toMillis())));
        return n == null ? 0 : n.intValue();
    }

    @Override
    public void reset(String key) {
        redis.delete(List.of(counterKey(key), lockKey(key)));
    }
}
