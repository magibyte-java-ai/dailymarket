package com.dailymarket.identity.repository;

import com.dailymarket.identity.domain.Role;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * code and label are citext. Parameters are cast to citext so the comparison is case-insensitive (a bound varchar
 * would make PostgreSQL compare as text). Permissions load lazily inside the service transaction.
 */
public interface RoleRepository extends JpaRepository<Role, Long> {

    @Query(value = "SELECT * FROM roles WHERE code = CAST(:code AS citext)", nativeQuery = true)
    Optional<Role> findByCode(@Param("code") String code);

    @Query(value = "SELECT * FROM roles WHERE label = CAST(:label AS citext)", nativeQuery = true)
    Optional<Role> findByLabel(@Param("label") String label);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM roles WHERE code = CAST(:code AS citext))", nativeQuery = true)
    boolean existsByCode(@Param("code") String code);

    @EntityGraph(attributePaths = "permissions")
    @Query("select r from Role r order by r.id")
    List<Role> findAllWithPermissions();
}
