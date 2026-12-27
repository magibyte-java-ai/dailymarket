package com.dailymarket.audit.controller;

import com.dailymarket.audit.dto.AuditEntryView;
import com.dailymarket.audit.dto.AuditFilter;
import com.dailymarket.audit.mapper.AuditMapper;
import com.dailymarket.audit.service.AuditService;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.PageQuery;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** admin.audit.list: GET /admin/audit-log */
@RestController
@RequestMapping("/admin/audit-log")
@PreAuthorize(Roles.IS_ADMIN)
public class AdminAuditController {

    /** Like the admin console (Settings > Staff & roles > Audit log): the "settings" permission, or "*". */
    static final String CAN_READ = "hasRole('ADMIN') and (hasAuthority('settings') or hasAuthority('*'))";

    private final AuditService audit;
    private final AuditMapper mapper;

    public AdminAuditController(AuditService audit, AuditMapper mapper) {
        this.audit = audit;
        this.mapper = mapper;
    }

    @GetMapping
    @PreAuthorize(CAN_READ)
    public ApiResponse<List<AuditEntryView>> list(@Valid @ModelAttribute AuditFilter filter, @ModelAttribute PageQuery page) {
        return ApiResponse.page(audit.search(filter, page), mapper::toView);
    }
}
