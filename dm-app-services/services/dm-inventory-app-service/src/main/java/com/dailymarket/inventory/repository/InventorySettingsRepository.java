package com.dailymarket.inventory.repository;

import com.dailymarket.inventory.domain.InventorySettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventorySettingsRepository extends JpaRepository<InventorySettings, Short> {

    default InventorySettings current() {
        return findById(InventorySettings.ID).orElseGet(InventorySettings::new);
    }
}
