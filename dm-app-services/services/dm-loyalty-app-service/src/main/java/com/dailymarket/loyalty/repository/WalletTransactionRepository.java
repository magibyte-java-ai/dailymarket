package com.dailymarket.loyalty.repository;

import com.dailymarket.loyalty.domain.WalletTransaction;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

    List<WalletTransaction> findByCustomerIdOrderByCreatedAtDescIdDesc(Long customerId, Pageable page);
}
