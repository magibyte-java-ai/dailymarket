package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.ZoneDay;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ZoneDayRepository extends JpaRepository<ZoneDay, ZoneDay.Key> {

    List<ZoneDay> findByZoneId(Long zoneId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from ZoneDay d where d.zoneId = :zoneId")
    void deleteByZoneId(Long zoneId);
}