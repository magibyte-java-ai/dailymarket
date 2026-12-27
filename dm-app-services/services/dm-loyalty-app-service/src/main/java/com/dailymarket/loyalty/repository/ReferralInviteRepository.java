package com.dailymarket.loyalty.repository;

import com.dailymarket.loyalty.domain.ReferralInvite;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReferralInviteRepository extends JpaRepository<ReferralInvite, Long> {

    List<ReferralInvite> findByReferralCodeIdOrderByCreatedAtDesc(Long referralCodeId);

    /** A friend who was invited by e-mail/phone signed up with the code: link the invite to the referral. */
    @Modifying
    @Query(value = """
            UPDATE referral_invites SET status = 'joined', referral_id = :referralId
             WHERE referral_code_id = :codeId AND referral_id IS NULL
               AND invitee_contact IN (CAST(:email AS citext), CAST(:phone AS citext))
            """, nativeQuery = true)
    int linkJoined(@Param("codeId") Long codeId, @Param("referralId") Long referralId,
                   @Param("email") String email, @Param("phone") String phone);

    @Modifying
    @Query("update ReferralInvite i set i.status = 'completed' where i.referralId = :referralId")
    int markCompleted(@Param("referralId") Long referralId);
}
