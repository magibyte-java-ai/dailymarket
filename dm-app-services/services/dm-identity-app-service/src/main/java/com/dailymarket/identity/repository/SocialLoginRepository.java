package com.dailymarket.identity.repository;

import com.dailymarket.identity.domain.UserSocialLogin;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SocialLoginRepository extends JpaRepository<UserSocialLogin, Long> {

    Optional<UserSocialLogin> findByProviderAndProviderSubject(String provider, String providerSubject);

    @Modifying
    @Query("delete from UserSocialLogin s where s.userId = :userId")
    int deleteAllForUser(@Param("userId") Long userId);
}
