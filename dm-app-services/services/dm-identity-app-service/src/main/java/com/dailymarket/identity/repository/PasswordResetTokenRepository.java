package com.dailymarket.identity.repository;

import com.dailymarket.identity.domain.PasswordResetToken;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PasswordResetTokenRepository extends JpaRepository<PasswordResetToken, Long> {

    Optional<PasswordResetToken> findByTokenHash(byte[] tokenHash);

    /** Using one link (or asking for a new one) invalidates the user's other open links. */
    @Modifying
    @Query("update PasswordResetToken t set t.usedAt = :at where t.userId = :userId and t.usedAt is null")
    int invalidateAll(@Param("userId") Long userId, @Param("at") OffsetDateTime at);

    @Modifying
    @Query("delete from PasswordResetToken t where t.userId = :userId")
    int deleteAllForUser(@Param("userId") Long userId);
}
