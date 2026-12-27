package com.dailymarket.loyalty.service;

import com.dailymarket.loyalty.domain.LoyaltySettings;
import com.dailymarket.loyalty.repository.LoyaltySettingsRepository;
import java.math.BigDecimal;
import org.springframework.stereotype.Service;

/** loyalty_settings row 1 (V3__reference_data). Falls back to the schema defaults if the row is missing. */
@Service
public class SettingsService {

    static final LoyaltySettings DEFAULTS = new LoyaltySettings(1, 100, 500, new BigDecimal("50.00"),
            new BigDecimal("10.00"), new BigDecimal("60.00"));

    private final LoyaltySettingsRepository settings;

    public SettingsService(LoyaltySettingsRepository settings) {
        this.settings = settings;
    }

    public LoyaltySettings current() {
        return settings.findById(LoyaltySettings.ID).orElse(DEFAULTS);
    }
}
