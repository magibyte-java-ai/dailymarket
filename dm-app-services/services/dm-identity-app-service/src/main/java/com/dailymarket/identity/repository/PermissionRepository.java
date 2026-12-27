package com.dailymarket.identity.repository;

import com.dailymarket.identity.domain.Permission;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PermissionRepository extends JpaRepository<Permission, Long> {

    List<Permission> findAllByOrderBySortOrderAsc();
}
