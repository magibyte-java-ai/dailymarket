package com.dailymarket.payment.repository;

import com.dailymarket.payment.domain.GatewayMessage;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GatewayMessageRepository extends JpaRepository<GatewayMessage, Long> {}
