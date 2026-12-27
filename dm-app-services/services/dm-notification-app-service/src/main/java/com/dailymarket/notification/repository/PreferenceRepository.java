package com.dailymarket.notification.repository;

import com.dailymarket.notification.domain.CustomerChannelPreference;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PreferenceRepository extends JpaRepository<CustomerChannelPreference, CustomerChannelPreference.Key> {

    List<CustomerChannelPreference> findByCustomerId(Long customerId);

    /** Upsert one switch; an older source_version never overwrites a newer one. */
    @Modifying
    @Query(value = """
            INSERT INTO customer_channel_preferences (customer_id, topic, channel, is_enabled, source_version)
            VALUES (:customerId, :topic, :channel, :enabled, :version)
            ON CONFLICT (customer_id, topic, channel) DO UPDATE
               SET is_enabled = EXCLUDED.is_enabled, source_version = EXCLUDED.source_version
             WHERE customer_channel_preferences.source_version <= EXCLUDED.source_version
            """, nativeQuery = true)
    int upsert(@Param("customerId") Long customerId, @Param("topic") String topic, @Param("channel") String channel,
               @Param("enabled") boolean enabled, @Param("version") long version);

    @Modifying
    @Query(value = "DELETE FROM customer_channel_preferences WHERE customer_id = :customerId", nativeQuery = true)
    int deleteAllForCustomer(@Param("customerId") Long customerId);
}
