package com.dailymarket.payment.repository;

import com.dailymarket.payment.domain.PaymentSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentSettingsRepository extends JpaRepository<PaymentSettings, Short> {}
