package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.DeliveryZone;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DeliveryZoneRepository extends JpaRepository<DeliveryZone, Long> {

    @Query(value = "SELECT * FROM delivery_zones WHERE code = CAST(:code AS citext)", nativeQuery = true)
    Optional<DeliveryZone> findByCode(String code);

    List<DeliveryZone> findAllByOrderByCodeAsc();

    /** Postcode → active zone, using the exclusion constraint's GiST index on zone_postcode_ranges. */
    @Query(value = """
            SELECT z.* FROM delivery_zones z
              JOIN zone_postcode_ranges r ON r.zone_id = z.id
             WHERE r.postcode_range @> CAST(:postcode AS integer) AND z.is_active
             LIMIT 1
            """, nativeQuery = true)
    Optional<DeliveryZone> findActiveByPostcode(int postcode);
}