package com.dailymarket.identity.repository;

import com.dailymarket.identity.domain.StaffMember;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StaffRepository extends JpaRepository<StaffMember, Long> {

    @EntityGraph(attributePaths = "role")
    Optional<StaffMember> findByPublicId(UUID publicId);

    /** Case-insensitive (citext; the parameter must be cast, see UserRepository). The role loads lazily. */
    @Query(value = "SELECT * FROM staff_members WHERE email = CAST(:email AS citext)", nativeQuery = true)
    Optional<StaffMember> findByEmail(@Param("email") String email);

    @EntityGraph(attributePaths = "role")
    Optional<StaffMember> findByInviteTokenHash(byte[] inviteTokenHash);

    @EntityGraph(attributePaths = "role")
    @Query("select s from StaffMember s order by s.fullName")
    List<StaffMember> findAllWithRole();

    long countByRoleId(Long roleId);

    /** Active staff on a locked (Owner) role: at least one must remain. */
    @Query("select count(s) from StaffMember s where s.active = true and s.role.locked = true")
    long countActiveOwners();

    @Query("select s.role.id, count(s) from StaffMember s group by s.role.id")
    List<Object[]> countByRole();

    /** Effective permissions (the staff_permissions view: locked roles get every permission; inactive staff none). */
    @Query(value = "SELECT permission_code::text FROM staff_permissions WHERE staff_member_id = :id ORDER BY 1", nativeQuery = true)
    List<String> permissionCodes(@Param("id") Long staffMemberId);
}
