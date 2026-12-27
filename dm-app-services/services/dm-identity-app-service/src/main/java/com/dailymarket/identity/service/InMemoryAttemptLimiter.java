package com.dailymarket.identity.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Per-instance limiter: only for the dev profile when Redis is absent (with several replicas the effective limit
 * would be multiplied by the replica count). Production uses {@link RedisAttemptLimiter}.
 */
public class InMemoryAttemptLimiter implements AttemptLimiter {

    private record Window(int count, Instant startedAt, Instant lockedUntil) {}

    private final ConcurrentMap<String, Window> windows = new ConcurrentHashMap<>();
    private final Clock clock;

    public InMemoryAttemptLimiter() {
        this(Clock.systemUTC());
    }

    InMemoryAttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Optional<Duration> lockedFor(String key) {
        Window w = windows.get(key);
        Instant now = clock.instant();
        if (w == null || w.lockedUntil() == null || !w.lockedUntil().isAfter(now)) return Optional.empty();
        return Optional.of(Duration.between(now, w.lockedUntil()));
    }

    @Override
    public int hit(String key, int max, Duration window, Duration lockFor) {
        Instant now = clock.instant();
        Window updated = windows.compute(key, (k, w) -> {
            if (w == null || w.startedAt().plus(window).isBefore(now)) w = new Window(0, now, null);
            int count = w.count() + 1;
            Instant locked = count >= max ? now.plus(lockFor) : w.lockedUntil();
            return new Window(count, w.startedAt(), locked);
        });
        if (windows.size() > 50_000) purge(now);
        return updated.count();
    }

    @Override
    public void reset(String key) {
        windows.remove(key);
    }

    private void purge(Instant now) {
        windows.entrySet().removeIf(e -> (e.getValue().lockedUntil() == null || e.getValue().lockedUntil().isBefore(now))
                && e.getValue().startedAt().plus(Duration.ofHours(2)).isBefore(now));
    }
}
