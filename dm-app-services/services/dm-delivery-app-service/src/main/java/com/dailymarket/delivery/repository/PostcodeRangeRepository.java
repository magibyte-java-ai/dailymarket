package com.dailymarket.delivery.repository;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * zone_postcode_ranges (int4range). Plain JDBC because the range type has no JPA mapping. The API uses inclusive
 * [from, to] pairs; the table stores half-open [from, to + 1).
 */
@Repository
public class PostcodeRangeRepository {

    private final JdbcTemplate jdbc;

    public PostcodeRangeRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Range(long zoneId, int from, int to) {}

    public List<Range> findAll() {
        return jdbc.query("""
                SELECT zone_id, lower(postcode_range) AS lo, upper(postcode_range) - 1 AS hi
                  FROM zone_postcode_ranges ORDER BY zone_id, lower(postcode_range)
                """, (rs, i) -> new Range(rs.getLong("zone_id"), rs.getInt("lo"), rs.getInt("hi")));
    }

    public void deleteByZone(long zoneId) {
        jdbc.update("DELETE FROM zone_postcode_ranges WHERE zone_id = ?", zoneId);
    }

    public void insert(long zoneId, int from, int to) {
        jdbc.update("INSERT INTO zone_postcode_ranges (zone_id, postcode_range) VALUES (?, int4range(?, ?, '[]'))",
                zoneId, from, to);
    }
}