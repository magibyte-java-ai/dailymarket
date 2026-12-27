package com.dailymarket.identity.mapper;

import com.dailymarket.identity.domain.StaffMember;
import com.dailymarket.identity.dto.AdminDtos.StaffView;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper
public interface StaffMapper {

    @Mapping(target = "id", expression = "java(s.getPublicId().toString())")
    @Mapping(target = "name", source = "fullName")
    @Mapping(target = "role", source = "role.code")
    @Mapping(target = "active", source = "active")
    @Mapping(target = "invited", expression = "java(s.isInvitePending())")
    // like the web app: invitedAt only while the invite is pending
    @Mapping(target = "invitedAt", expression = "java(s.isInvitePending() ? s.getInvitedAt() : null)")
    StaffView toView(StaffMember s);
}
