package com.dailymarket.inventory.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Releases 'held' reservations whose expires_at passed (safe on every replica: FOR UPDATE SKIP LOCKED). */
@Component
public class ReservationExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);
    private static final int BATCH = 200;

    private final ReservationService reservations;

    public ReservationExpiryJob(ReservationService reservations) {
        this.reservations = reservations;
    }

    @Scheduled(fixedDelayString = "${dm.inventory.expiry-sweep-ms:60000}", initialDelayString = "${dm.inventory.expiry-sweep-ms:60000}")
    public void sweep() {
        try {
            int n;
            int total = 0;
            do {
                n = reservations.releaseExpired(BATCH);
                total += n;
            } while (n == BATCH);
            if (total > 0) log.info("Released {} expired stock reservation(s)", total);
        } catch (RuntimeException e) {
            log.warn("Reservation expiry sweep failed: {}", e.getMessage());
        }
    }
}
