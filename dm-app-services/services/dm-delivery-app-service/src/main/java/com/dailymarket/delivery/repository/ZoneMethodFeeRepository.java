package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.ZoneMethodFee;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ZoneMethodFeeRepository extends JpaRepository<ZoneMethodFee, ZoneMethodFee.Key> {

    List<ZoneMethodFee> findByZoneId(Long zoneId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ZoneMethodFee f where f.zoneId = :zoneId")
    void deleteByZoneId(Long zoneId);
}