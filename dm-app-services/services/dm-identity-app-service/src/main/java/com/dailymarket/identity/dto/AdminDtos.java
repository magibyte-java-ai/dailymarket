package com.dailymarket.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;

/** admin.staff.* and admin.roles.* and the internal user status call. */
public final class AdminDtos {
    private AdminDtos() {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StaffView(String id, String name, String email, String role, boolean active, boolean invited,
                            OffsetDateTime invitedAt, OffsetDateTime lastLoginAt) {}

    public record StaffSaveRequest(
            @NotBlank(message = "Enter a name and a valid e-mail.") @Size(max = 120) String name,
            @NotBlank(message = "Enter a name and a valid e-mail.") @Email(message = "Enter a name and a valid e-mail.") @Size(max = 254) String email,
            @NotBlank(message = "Pick a role") @Size(max = 60) String role,
            Boolean active) {}

    public record PermissionView(String id, String label) {}

    public record RoleView(String id, String label, List<String> permissions, boolean locked, long staffCount) {}

    public record RolesView(List<PermissionView> permissions, List<RoleView> roles) {}

    public record RoleSaveRequest(
            @Size(min = 1, max = 30, message = "Role names are up to 30 characters.") String label,
            @Size(max = 50) List<@NotBlank String> permissions,
            @Size(max = 60) String copyFrom) {}

    public record UserStatusRequest(
            @NotBlank @Pattern(regexp = "^(active|blocked)$", message = "status must be active or blocked") String status) {}

    // ------------------------------------------------------------------ internal: dm-customer-app-service's account page

    /** POST /internal/users/lookup */
    public record UserLookupRequest(@NotNull @Size(max = 500) List<@NotNull Long> ids) {}

    /** The login record dm-customer-app-service shows on My Account and the admin customer page. {@code phone} is E.164 (+60...). */
    public record InternalUserView(Long userId, String email, String phone, boolean hasPassword, OffsetDateTime lastLoginAt) {}

    /** PATCH /internal/users/{id}/credentials: every field optional; phone arrives as 01xxxxxxxx. */
    public record CredentialsRequest(
            @Email(message = "Enter a valid email address") @Size(max = 254) String email,
            @Size(max = 20) String phone,
            @Size(max = 128) String currentPassword,
            @Size(min = 8, max = 128, message = "Password must be at least 8 characters") String password) {}

    /** POST /internal/users/{id}/password/verify */
    public record PasswordVerifyRequest(@NotNull(message = "Enter your password") @Size(max = 128) String password) {}
}