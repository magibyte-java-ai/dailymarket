package com.dailymarket.catalog.repository;

import com.dailymarket.catalog.domain.MediaAsset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MediaAssetRepository extends JpaRepository<MediaAsset, Long> {
    Optional<MediaAsset> findByPublicId(UUID publicId);

    Optional<MediaAsset> findByStorageKey(String storageKey);
}
