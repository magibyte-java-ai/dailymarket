package com.dailymarket.customer.repository;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The data-export worker's queue operations on data_export_requests, in plain SQL so several instances can run the
 * worker safely (FOR UPDATE SKIP LOCKED).
 */
@Repository
public class ExportJobRepository {

    private final JdbcTemplate jdbc;

    public ExportJobRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Job(Long id, Long customerId) {}

    /** Claims up to {@code limit} queued requests (and 'running' ones stuck since before {@code staleBefore}). */
    public List<Job> claim(int limit, OffsetDateTime staleBefore) {
        return jdbc.query("""
                UPDATE data_export_requests SET status = 'running'
                 WHERE id IN (SELECT id FROM data_export_requests
                               WHERE status = 'queued' OR (status = 'running' AND updated_at < ?)
                               ORDER BY created_at
                               LIMIT ? FOR UPDATE SKIP LOCKED)
                RETURNING id, customer_id
                """, (rs, i) -> new Job(rs.getLong(1), rs.getLong(2)), Timestamp.from(staleBefore.toInstant()), limit);
    }

    /** @return false when the request is gone (account deleted meanwhile) or no longer running. */
    public boolean markReady(Long id, String url, OffsetDateTime expiresAt) {
        return jdbc.update("""
                UPDATE data_export_requests SET status = 'ready', file_url = ?, expires_at = ?, completed_at = now()
                 WHERE id = ? AND status = 'running'
                """, url, Timestamp.from(expiresAt.toInstant()), id) == 1;
    }

    public void markFailed(Long id) {
        jdbc.update("UPDATE data_export_requests SET status = 'failed', completed_at = now() WHERE id = ? AND status = 'running'", id);
    }

    /** Ready requests whose link has expired: the worker deletes the file and marks them expired. */
    public List<Job> expired(OffsetDateTime now, int limit) {
        return jdbc.query("""
                SELECT id, customer_id FROM data_export_requests
                 WHERE status = 'ready' AND expires_at < ? ORDER BY expires_at LIMIT ?
                """, (rs, i) -> new Job(rs.getLong(1), rs.getLong(2)), Timestamp.from(now.toInstant()), limit);
    }

    public void markExpired(Long id) {
        jdbc.update("UPDATE data_export_requests SET status = 'expired' WHERE id = ? AND status = 'ready'", id);
    }
}
