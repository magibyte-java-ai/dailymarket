package com.dailymarket.platform.events;

import java.time.Instant;

/** Published by dm-customer-app-service. */
public final class CustomerEvents {
    private CustomerEvents() {}

    /** profile.changed */
    public record CustomerProfileChangedEvent(
            Long customerId, String fullName, String email, String phone, String language, Instant occurredAt) {}

    /** customer.deleted: PDPA erasure. Every service anonymises or purges this customer's data. */
    public record CustomerDeletedEvent(Long customerId, Instant occurredAt) {}
}
