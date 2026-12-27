package com.dailymarket.loyalty.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Ledger writes and fresh balance reads in plain SQL.
 *
 * <ul>
 *   <li>Inserts use {@code ON CONFLICT ON CONSTRAINT uq_*_reference DO NOTHING}: an entry for the same
 *       (reference, type[, bucket]) can only exist once, so redelivered events can never double-book.</li>
 *   <li>The BEFORE INSERT triggers lock the account and refuse overdrafts (INSUFFICIENT_BALANCE, POINTS_TOO_FEW)
 *       and debits on frozen wallets (WALLET_FROZEN); those errors surface as DataAccessExceptions that the platform
 *       translates to 422s. The rules are not duplicated here.</li>
 *   <li>Balances are read with SQL after a write (not through the JPA view entities, which the persistence context
 *       could have cached earlier in the same transaction).</li>
 * </ul>
 */
@Repository
public class LedgerRepository {

    private final JdbcTemplate jdbc;

    public LedgerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Entry(Long id, UUID publicId, OffsetDateTime createdAt) {}

    /** Creates the wallet and points accounts if missing. */
    public void ensureAccounts(Long customerId) {
        jdbc.update("INSERT INTO wallet_accounts (customer_id) VALUES (?) ON CONFLICT DO NOTHING", customerId);
        jdbc.update("INSERT INTO points_accounts (customer_id) VALUES (?) ON CONFLICT DO NOTHING", customerId);
    }

    public boolean walletExists(Long customerId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM wallet_accounts WHERE customer_id = ?", Integer.class, customerId);
        return n != null && n > 0;
    }

    public int freezeWallet(Long customerId) {
        return jdbc.update("UPDATE wallet_accounts SET is_frozen = true WHERE customer_id = ? AND NOT is_frozen", customerId);
    }

    /** @return the new entry, or empty if an entry for this reference and type already exists. */
    public Optional<Entry> insertWallet(Long customerId, String type, BigDecimal amount, String note,
                                        String referenceType, String referenceId, Long staffMemberId) {
        List<Entry> rows = jdbc.query("""
                INSERT INTO wallet_transactions (customer_id, transaction_type, amount, note, reference_type, reference_id, staff_member_id)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT ON CONSTRAINT uq_wallet_transactions_reference DO NOTHING
                RETURNING id, public_id, created_at
                """, (rs, i) -> new Entry(rs.getLong(1), rs.getObject(2, UUID.class), rs.getObject(3, OffsetDateTime.class)),
                customerId, type, amount, note, referenceType, referenceId, staffMemberId);
        return rows.stream().findFirst();
    }

    public Optional<Entry> insertPoints(Long customerId, String type, String bucket, int points, String note,
                                        String referenceType, String referenceId, LocalDate expiresOn) {
        List<Entry> rows = jdbc.query("""
                INSERT INTO points_transactions (customer_id, transaction_type, balance_bucket, points, note, reference_type, reference_id, expires_on)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT ON CONSTRAINT uq_points_transactions_reference DO NOTHING
                RETURNING id, public_id, created_at
                """, (rs, i) -> new Entry(rs.getLong(1), rs.getObject(2, UUID.class), rs.getObject(3, OffsetDateTime.class)),
                customerId, type, bucket, points, note, referenceType, referenceId, expiresOn == null ? null : Date.valueOf(expiresOn));
        return rows.stream().findFirst();
    }

    /** Amount of the wallet entry for a reference and type (e.g. the spend on an order), if any. */
    public Optional<BigDecimal> walletAmount(String referenceType, String referenceId, String type) {
        return jdbc.query("SELECT amount FROM wallet_transactions WHERE reference_type = ? AND reference_id = ? AND transaction_type = ?",
                (rs, i) -> rs.getBigDecimal(1), referenceType, referenceId, type).stream().findFirst();
    }

    /** Net points in a bucket for one reference (e.g. points still pending for an order). */
    public int pointsFor(Long customerId, String referenceType, String referenceId, String bucket) {
        Integer n = jdbc.queryForObject("""
                SELECT coalesce(sum(points), 0) FROM points_transactions
                 WHERE customer_id = ? AND reference_type = ? AND reference_id = ? AND balance_bucket = ?
                """, Integer.class, customerId, referenceType, referenceId, bucket);
        return n == null ? 0 : n;
    }

    public Optional<Integer> pointsOf(String referenceType, String referenceId, String type, String bucket) {
        return jdbc.query("""
                SELECT points FROM points_transactions
                 WHERE reference_type = ? AND reference_id = ? AND transaction_type = ? AND balance_bucket = ?
                """, (rs, i) -> rs.getInt(1), referenceType, referenceId, type, bucket).stream().findFirst();
    }

    public BigDecimal walletBalance(Long customerId) {
        BigDecimal b = jdbc.queryForObject("SELECT coalesce(sum(amount), 0) FROM wallet_transactions WHERE customer_id = ?",
                BigDecimal.class, customerId);
        return b == null ? BigDecimal.ZERO : b;
    }

    public int availablePoints(Long customerId) {
        Integer n = jdbc.queryForObject("""
                SELECT coalesce(sum(points), 0) FROM points_transactions WHERE customer_id = ? AND balance_bucket = 'available'
                """, Integer.class, customerId);
        return n == null ? 0 : n;
    }

    public boolean codeExists(String code) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM referral_codes WHERE code = CAST(? AS citext)", Integer.class, code);
        return n != null && n > 0;
    }

    /** invitee_contact is citext: compare as citext (a bound varchar would compare case-sensitively). */
    public boolean inviteExists(Long referralCodeId, String contact) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM referral_invites WHERE referral_code_id = ? AND invitee_contact = CAST(? AS citext)
                """, Integer.class, referralCodeId, contact);
        return n != null && n > 0;
    }

    /** @return true if inserted (false: the customer already has a code, or the code was taken meanwhile). */
    public boolean insertReferralCode(Long customerId, String code) {
        return jdbc.update("INSERT INTO referral_codes (customer_id, code) VALUES (?, ?) ON CONFLICT DO NOTHING", customerId, code) == 1;
    }

    /** @return the referral id when created now; empty if the referee already has one. */
    public Optional<Long> insertReferral(Long referralCodeId, Long refereeId, BigDecimal reward) {
        return jdbc.query("""
                INSERT INTO referrals (referral_code_id, referee_customer_id, reward_amount) VALUES (?, ?, ?)
                ON CONFLICT (referee_customer_id) DO NOTHING RETURNING id
                """, (rs, i) -> rs.getLong(1), referralCodeId, refereeId, reward).stream().findFirst();
    }
}
