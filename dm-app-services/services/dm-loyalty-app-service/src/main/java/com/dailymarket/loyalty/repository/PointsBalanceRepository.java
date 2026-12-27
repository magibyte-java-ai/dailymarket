package com.dailymarket.loyalty.repository;

import com.dailymarket.loyalty.domain.PointsBalance;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PointsBalanceRepository extends JpaRepository<PointsBalance, Long> {
}
