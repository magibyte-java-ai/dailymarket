package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.ZoneDeliveryOption;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ZoneDeliveryOptionRepository extends JpaRepository<ZoneDeliveryOption, ZoneDeliveryOption.Key> {

    /** The methods and fees offered at a postcode (WHERE postcode_range @> 50480). */
    @Query(value = "SELECT * FROM zone_delivery_options WHERE postcode_range @> CAST(:postcode AS integer)", nativeQuery = true)
    List<ZoneDeliveryOption> findByPostcode(int postcode);
}