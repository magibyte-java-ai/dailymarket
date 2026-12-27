package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.Driver;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DriverRepository extends JpaRepository<Driver, Long> {

    Optional<Driver> findByPublicId(UUID publicId);
}