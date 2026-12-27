package com.dailymarket.customer.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Idempotent inserts used by the USER_REGISTERED consumer (ON CONFLICT DO NOTHING), and the
 * notification-preference purge used by account deletion.
 */
@Repository
public class RegistrationRepository {

    private final JdbcTemplate jdbc;

    public RegistrationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return true if the profile was created now, false if it already existed. */
    public boolean insertProfile(Long id, String fullName, String language) {
        return jdbc.update("""
                INSERT INTO customer_profiles (id, full_name, display_name, preferred_language)
                VALUES (?, ?, ?, ?) ON CONFLICT (id) DO NOTHING
                """, id, fullName, displayName(fullName), language) == 1;
    }

    public void insertPreference(Long customerId, String topic, String channel, boolean enabled) {
        jdbc.update("""
                INSERT INTO notification_preferences (customer_id, topic, channel, is_enabled)
                VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING
                """, customerId, topic, channel, enabled);
    }

    /** (topic, channel, enabled) rows of notification_preferences. */
    public record Preference(String topic, String channel, boolean enabled) {}

    public java.util.List<Preference> preferences(Long customerId) {
        return jdbc.query("SELECT topic, channel, is_enabled FROM notification_preferences WHERE customer_id = ?",
                (rs, i) -> new Preference(rs.getString(1), rs.getString(2), rs.getBoolean(3)), customerId);
    }

    public int deletePreferences(Long customerId) {
        return jdbc.update("DELETE FROM notification_preferences WHERE customer_id = ?", customerId);
    }

    /** "Priya Sharma" → "Priya S." (what reviews show). */
    public static String displayName(String fullName) {
        if (fullName == null || fullName.isBlank()) return null;
        String[] parts = fullName.trim().split("\\s+");
        String name = parts.length == 1 ? parts[0] : parts[0] + " " + parts[parts.length - 1].charAt(0) + ".";
        return name.length() > 60 ? name.substring(0, 60) : name;
    }
}
