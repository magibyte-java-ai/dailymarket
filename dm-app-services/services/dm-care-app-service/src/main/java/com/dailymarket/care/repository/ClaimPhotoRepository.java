package com.dailymarket.care.repository;

import com.dailymarket.care.domain.ClaimPhoto;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClaimPhotoRepository extends JpaRepository<ClaimPhoto, Long> {

    List<ClaimPhoto> findByClaimIdInOrderByPositionAsc(Collection<Long> claimIds);
}