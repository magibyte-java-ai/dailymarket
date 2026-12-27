package com.dailymarket.customer.repository;

import com.dailymarket.customer.domain.DataExportRequest;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DataExportRequestRepository extends JpaRepository<DataExportRequest, Long> {

    Optional<DataExportRequest> findFirstByCustomerIdOrderByCreatedAtDesc(Long customerId);

    @Modifying
    @Query("delete from DataExportRequest r where r.customerId = :customerId")
    int deleteByCustomer(@Param("customerId") Long customerId);
}
