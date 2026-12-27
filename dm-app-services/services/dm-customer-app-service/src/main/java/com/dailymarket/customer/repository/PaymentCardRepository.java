package com.dailymarket.customer.repository;

import com.dailymarket.customer.domain.PaymentCard;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentCardRepository extends JpaRepository<PaymentCard, Long> {

    List<PaymentCard> findByCustomerIdOrderByDefaultCardDescCreatedAtDesc(Long customerId);

    Optional<PaymentCard> findByPublicIdAndCustomerId(UUID publicId, Long customerId);

    @Modifying
    @Query("delete from PaymentCard c where c.customerId = :customerId")
    int deleteByCustomer(@Param("customerId") Long customerId);
}
