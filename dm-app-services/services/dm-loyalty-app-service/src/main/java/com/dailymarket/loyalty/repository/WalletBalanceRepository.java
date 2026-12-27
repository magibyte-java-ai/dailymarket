package com.dailymarket.loyalty.repository;

import com.dailymarket.loyalty.domain.WalletBalance;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletBalanceRepository extends JpaRepository<WalletBalance, Long> {
}
