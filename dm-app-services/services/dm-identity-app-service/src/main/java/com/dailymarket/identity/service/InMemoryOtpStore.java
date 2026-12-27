package com.dailymarket.identity.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Per-instance OTP store: only for the dev profile when Redis is absent (a code is valid only on the replica that
 * issued it). Production uses {@link RedisOtpStore}.
 */
public class InMemoryOtpStore implements OtpStore {

    private final ConcurrentMap<String, Pending> pending = new ConcurrentHashMap<>();
    private final Clock clock;

    public InMemoryOtpStore() {
        this(Clock.systemUTC());
    }

    InMemoryOtpStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void put(String phone, byte[] codeHash, Instant expiresAt) {
        pending.put(phone, new Pending(codeHash, clock.instant(), expiresAt, 0));
        if (pending.size() > 50_000) pending.values().removeIf(p -> p.expiresAt().isBefore(clock.instant()));
    }

    @Override
    public Optional<Pending> get(String phone) {
        Pending p = pending.get(phone);
        if (p == null) return Optional.empty();
        if (p.expiresAt().isBefore(clock.instant())) {
            pending.remove(phone, p);
            return Optional.empty();
        }
        return Optional.of(p);
    }

    @Override
    public int failedAttempt(String phone) {
        Pending p = pending.computeIfPresent(phone, (k, v) -> new Pending(v.codeHash(), v.sentAt(), v.expiresAt(), v.attempts() + 1));
        return p == null ? Integer.MAX_VALUE : p.attempts();
    }

    @Override
    public void remove(String phone) {
        pending.remove(phone);
    }
}
