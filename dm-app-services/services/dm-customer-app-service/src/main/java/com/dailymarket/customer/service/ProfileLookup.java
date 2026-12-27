package com.dailymarket.customer.service;

import com.dailymarket.customer.domain.CustomerProfile;
import com.dailymarket.customer.repository.CustomerProfileRepository;
import com.dailymarket.platform.error.ApiException;
import org.springframework.stereotype.Component;

/** Shared "the caller's live profile, or 404" lookup. Deleted (anonymised) profiles count as missing. */
@Component
public class ProfileLookup {

    private final CustomerProfileRepository profiles;

    public ProfileLookup(CustomerProfileRepository profiles) {
        this.profiles = profiles;
    }

    public CustomerProfile active(Long customerId) {
        return profiles.findById(customerId)
                .filter(p -> !p.isDeleted())
                .orElseThrow(() -> ApiException.notFound("customer", CustomerIds.format(customerId)));
    }

    public CustomerProfile any(Long customerId) {
        return profiles.findById(customerId)
                .orElseThrow(() -> ApiException.notFound("customer", CustomerIds.format(customerId)));
    }
}
