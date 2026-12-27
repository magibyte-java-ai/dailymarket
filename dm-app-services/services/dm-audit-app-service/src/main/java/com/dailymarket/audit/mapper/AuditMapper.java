package com.dailymarket.audit.mapper;

import com.dailymarket.audit.domain.AuditEvent;
import com.dailymarket.audit.dto.AuditEntryView;
import com.dailymarket.audit.service.AuditService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

@Mapper
public interface AuditMapper {

    @Mapping(target = "id", expression = "java(\"au_\" + e.getId())")
    @Mapping(target = "at", source = "createdAt")
    @Mapping(target = "staff", expression = "java(staffLabel(e))")
    @Mapping(target = "staffId", expression = "java(e.getStaffMemberId() == null ? null : String.valueOf(e.getStaffMemberId()))")
    @Mapping(target = "service", source = "serviceName")
    @Mapping(target = "actionCode", source = "afterState", qualifiedByName = "actionCode")
    @Mapping(target = "details", source = "afterState", qualifiedByName = "details")
    AuditEntryView toView(AuditEvent e);

    default String staffLabel(AuditEvent e) {
        if (e.getStaffName() != null && !e.getStaffName().isBlank()) return e.getStaffName();
        return "System";
    }

    @Named("actionCode")
    default String actionCode(Map<String, Object> after) {
        Object code = after == null ? null : after.get(AuditService.ACTION_CODE_KEY);
        return code == null ? "" : code.toString();
    }

    @Named("details")
    default Map<String, Object> details(Map<String, Object> after) {
        if (after == null) return null;
        Map<String, Object> copy = new LinkedHashMap<>(after);
        copy.remove(AuditService.ACTION_CODE_KEY);
        return copy;
    }
}
