package com.dailymarket.customer.repository;

import com.dailymarket.customer.domain.WishlistItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistItemRepository extends JpaRepository<WishlistItem, WishlistItem.Key> {

    List<WishlistItem> findByCustomerIdOrderByCreatedAtDesc(Long customerId);

    List<WishlistItem> findByCustomerIdOrderByCreatedAtAsc(Long customerId);

    @Modifying
    @Query("delete from WishlistItem w where w.customerId = :customerId")
    int deleteByCustomer(@Param("customerId") Long customerId);
}
