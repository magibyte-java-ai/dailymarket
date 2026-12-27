package com.dailymarket.loyalty.repository;

import com.dailymarket.loyalty.domain.WalletAccount;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletAccountRepository extends JpaRepository<WalletAccount, Long> {
}
