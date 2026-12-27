package com.dailymarket.identity.service;

import java.time.Duration;
import java.util.Optional;

/**
 * Fixed-window counters with lockout (login failures, OTP sends, reset requests). Implementations:
 * {@link RedisAttemptLimiter} (shared by every replica; the default) and {@link InMemoryAttemptLimiter}
 * (dev without Redis). Chosen by {@code dm.identity.state-store}.
 */
public interface AttemptLimiter {

    /** Time left on a lockout for this key, if any. */
    Optional<Duration> lockedFor(String key);

    /**
     * Counts one attempt. When the count reaches {@code max} within {@code window}, the key is locked for {@code lockFor}.
     * @return the count in the current window
     */
    int hit(String key, int max, Duration window, Duration lockFor);

    void reset(String key);
}
