package com.dailymarket.customer.repository;

import com.dailymarket.customer.domain.CustomerAddress;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerAddressRepository extends JpaRepository<CustomerAddress, Long> {

    List<CustomerAddress> findByCustomerIdOrderByDefaultAddressDescCreatedAtAsc(Long customerId);

    /** The address book in the order the addresses were added (what the storefront shows). */
    List<CustomerAddress> findByCustomerIdOrderByCreatedAtAscIdAsc(Long customerId);

    Optional<CustomerAddress> findFirstByCustomerIdOrderByCreatedAtAscIdAsc(Long customerId);

    Optional<CustomerAddress> findByPublicIdAndCustomerId(UUID publicId, Long customerId);

    Optional<CustomerAddress> findFirstByCustomerIdAndDefaultAddressTrue(Long customerId);

    Optional<CustomerAddress> findFirstByCustomerIdOrderByCreatedAtDesc(Long customerId);

    long countByCustomerId(Long customerId);

    List<CustomerAddress> findByCustomerIdInAndDefaultAddressTrue(java.util.Collection<Long> customerIds);

    /** Clears the preferred flag before another address takes it (partial unique index: one default per customer). */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("update CustomerAddress a set a.defaultAddress = false where a.customerId = :customerId and a.defaultAddress = true and a.id <> :keepId")
    int clearDefault(@Param("customerId") Long customerId, @Param("keepId") Long keepId);

    @Modifying
    @Query("delete from CustomerAddress a where a.customerId = :customerId")
    int deleteByCustomer(@Param("customerId") Long customerId);
}
