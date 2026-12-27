package com.dailymarket.identity.service;

import java.time.Instant;
import java.util.Optional;

/**
 * Pending OTP codes by phone (sha256 of phone:code only, never the code). Implementations:
 * {@link RedisOtpStore} (shared by every replica; the default) and {@link InMemoryOtpStore} (dev without Redis).
 * Chosen by {@code dm.identity.state-store} (see {@code IdentityStateConfiguration}).
 */
public interface OtpStore {

    record Pending(byte[] codeHash, Instant sentAt, Instant expiresAt, int attempts) {}

    /** Stores a new code for the phone (replacing any earlier one) with {@code attempts = 0}. */
    void put(String phone, byte[] codeHash, Instant expiresAt);

    /** The pending code, or empty when there is none or it expired. */
    Optional<Pending> get(String phone);

    /** Counts one wrong guess. @return the attempts used so far, including this one ({@link Integer#MAX_VALUE} if none pending). */
    int failedAttempt(String phone);

    void remove(String phone);
}
