package com.dailymarket.delivery.repository;

import com.dailymarket.delivery.domain.Location;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface LocationRepository extends JpaRepository<Location, Long> {

    String SELECT = """
            SELECT l.name AS name, l.area AS area, l.postcode AS postcode, l.is_popular AS popular,
                   z.code AS zoneCode, z.name AS zoneName
              FROM locations l
              LEFT JOIN LATERAL (
                   SELECT dz.code::text AS code, dz.name FROM zone_postcode_ranges r
                     JOIN delivery_zones dz ON dz.id = r.zone_id AND dz.is_active
                    WHERE r.postcode_range @> l.postcode::integer LIMIT 1) z ON true
            """;

    /** delivery.locations?q= (prototype): name or area contains the text, or the postcode starts with it. */
    @Query(value = SELECT + """
             WHERE strpos(lower(l.name), lower(:q)) > 0 OR strpos(lower(l.area), lower(:q)) > 0
                OR left(l.postcode, length(:q)) = :q
             ORDER BY l.id
             LIMIT :limit
            """, nativeQuery = true)
    List<LocationRow> search(String q, int limit);

    /** delivery.locations without q: every location (the dialog shows the popular ones). */
    @Query(value = SELECT + " ORDER BY l.id LIMIT :limit", nativeQuery = true)
    List<LocationRow> all(int limit);

    interface LocationRow {
        String getName();
        String getArea();
        String getPostcode();
        Boolean getPopular();
        String getZoneCode();
        String getZoneName();
    }
}