package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.DeliverySettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliverySettingsRepository extends JpaRepository<DeliverySettings, Short> {}