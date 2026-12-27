package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.BlackoutDate;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BlackoutDateRepository extends JpaRepository<BlackoutDate, Long> {

    List<BlackoutDate> findByBlackoutDateBetweenOrderByBlackoutDateAsc(LocalDate from, LocalDate to);

    List<BlackoutDate> findAllByOrderByBlackoutDateAsc();
}