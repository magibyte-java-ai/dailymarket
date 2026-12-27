package com.dailymarket.identity.controller;

import com.dailymarket.identity.dto.AdminDtos.RoleSaveRequest;
import com.dailymarket.identity.dto.AdminDtos.RoleView;
import com.dailymarket.identity.dto.AdminDtos.RolesView;
import com.dailymarket.identity.dto.AdminDtos.StaffSaveRequest;
import com.dailymarket.identity.dto.AdminDtos.StaffView;
import com.dailymarket.identity.mapper.StaffMapper;
import com.dailymarket.identity.service.RoleService;
import com.dailymarket.identity.service.StaffService;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * admin.staff.* and admin.roles.* (Settings › Staff &amp; roles). Reading needs ADMIN; changing needs the
 * "settings" permission (Owner and manager-level roles), or "*" on dev tokens.
 */
@RestController
@RequestMapping("/admin")
@PreAuthorize(Roles.IS_ADMIN)
public class AdminStaffController {

    static final String CAN_MANAGE = "hasRole('ADMIN') and (hasAuthority('settings') or hasAuthority('*'))";

    private final StaffService staff;
    private final RoleService roles;
    private final StaffMapper mapper;

    public AdminStaffController(StaffService staff, RoleService roles, StaffMapper mapper) {
        this.staff = staff;
        this.roles = roles;
        this.mapper = mapper;
    }

    @GetMapping("/staff")
    @PreAuthorize(CAN_MANAGE)
    public ApiResponse<List<StaffView>> listStaff() {
        return ApiResponse.of(staff.list().stream().map(mapper::toView).toList());
    }

    /** id = staff public id, or "new" to invite. */
    @PutMapping("/staff/{id}")
    @PreAuthorize(CAN_MANAGE)
    public ResponseEntity<ApiResponse<StaffView>> saveStaff(@PathVariable String id, @Valid @RequestBody StaffSaveRequest body,
                                                            CurrentUser me) {
        StaffService.Saved saved = staff.save(id, body, me.userId());
        StaffView v = mapper.toView(saved.staff());
        StaffView view = new StaffView(v.id(), v.name(), v.email(), v.role(), v.active(), saved.created() || v.invited(),
                v.invitedAt(), v.lastLoginAt());
        return saved.created()
                ? ResponseEntity.created(URI.create("/admin/staff/" + view.id())).body(ApiResponse.of(view))
                : ResponseEntity.ok(ApiResponse.of(view));
    }

    @DeleteMapping("/staff/{id}")
    @PreAuthorize(CAN_MANAGE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteStaff(@PathVariable String id, CurrentUser me) {
        staff.delete(id, me.userId());
    }

    @GetMapping("/roles")
    @PreAuthorize(CAN_MANAGE)
    public ApiResponse<RolesView> listRoles() {
        return ApiResponse.of(roles.list());
    }

    /** id = role code, or "new". */
    @PutMapping("/roles/{id}")
    @PreAuthorize(CAN_MANAGE)
    public ResponseEntity<ApiResponse<RoleView>> saveRole(@PathVariable String id, @Valid @RequestBody RoleSaveRequest body) {
        RoleView view = roles.save(id, body);
        return "new".equals(id)
                ? ResponseEntity.created(URI.create("/admin/roles/" + view.id())).body(ApiResponse.of(view))
                : ResponseEntity.ok(ApiResponse.of(view));
    }

    @DeleteMapping("/roles/{id}")
    @PreAuthorize(CAN_MANAGE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRole(@PathVariable String id) {
        roles.delete(id);
    }
}
