package com.dailymarket.content.repository;

import com.dailymarket.content.domain.Banner;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface BannerRepository extends JpaRepository<Banner, Long>, JpaSpecificationExecutor<Banner> {
    Optional<Banner> findBySlug(String slug);

    boolean existsBySlug(String slug);

    List<Banner> findAllByOrderBySortOrderAscIdAsc();

    List<Banner> findByActiveTrueOrderBySortOrderAscIdAsc();
}