package com.dailymarket.identity.repository;

import com.dailymarket.identity.domain.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * Case-insensitive. The parameter is cast to citext: a plain bound varchar makes PostgreSQL compare as text
     * (case-sensitive), even though the column is citext.
     */
    @Query(value = "SELECT * FROM users WHERE email = CAST(:email AS citext)", nativeQuery = true)
    Optional<User> findByEmail(@Param("email") String email);

    Optional<User> findByPhone(String phone);
}
