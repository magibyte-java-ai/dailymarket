package com.dailymarket.loyalty.repository;

import com.dailymarket.loyalty.domain.LoyaltySettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LoyaltySettingsRepository extends JpaRepository<LoyaltySettings, Short> {
}
