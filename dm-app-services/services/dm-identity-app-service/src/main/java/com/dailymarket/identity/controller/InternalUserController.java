package com.dailymarket.identity.controller;

import com.dailymarket.identity.dto.AdminDtos.CredentialsRequest;
import com.dailymarket.identity.dto.AdminDtos.InternalUserView;
import com.dailymarket.identity.dto.AdminDtos.PasswordVerifyRequest;
import com.dailymarket.identity.dto.AdminDtos.UserLookupRequest;
import com.dailymarket.identity.dto.AdminDtos.UserStatusRequest;
import com.dailymarket.identity.service.UserAccountService;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Identity's internal API (service to service, never routed by the gateway):
 * <ul>
 *   <li>PATCH /internal/users/{userId}/status { status: active|blocked } &rarr; 204 (dm-customer-app-service's admin update)</li>
 *   <li>POST /internal/users/lookup { ids } &rarr; [ { userId, email, phone, hasPassword, lastLoginAt } ]</li>
 *   <li>GET /internal/users/by-email?email= &rarr; the same record, or 404</li>
 *   <li>PATCH /internal/users/{id}/credentials { email?, phone?, currentPassword?, password? } &rarr; the record
 *       (403 WRONG_PASSWORD, 409 EMAIL_TAKEN / PHONE_TAKEN)</li>
 *   <li>POST /internal/users/{id}/password/verify { password } &rarr; 204, or 403 WRONG_PASSWORD</li>
 * </ul>
 */
@RestController
public class InternalUserController {

    private final UserAccountService accounts;

    public InternalUserController(UserAccountService accounts) {
        this.accounts = accounts;
    }

    @PatchMapping("/internal/users/{userId}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setStatus(@PathVariable Long userId, @Valid @RequestBody UserStatusRequest body) {
        accounts.setStatus(userId, body.status());
    }

    @PostMapping("/internal/users/lookup")
    public ApiResponse<List<InternalUserView>> lookup(@Valid @RequestBody UserLookupRequest body) {
        return ApiResponse.of(accounts.lookup(body.ids()));
    }

    @GetMapping("/internal/users/by-email")
    public ApiResponse<InternalUserView> byEmail(@RequestParam String email) {
        return ApiResponse.of(accounts.byEmail(email));
    }

    @PatchMapping("/internal/users/{userId}/credentials")
    public ApiResponse<InternalUserView> credentials(@PathVariable Long userId, @Valid @RequestBody CredentialsRequest body) {
        return ApiResponse.of(accounts.updateCredentials(userId, body));
    }

    @PostMapping("/internal/users/{userId}/password/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyPassword(@PathVariable Long userId, @Valid @RequestBody PasswordVerifyRequest body) {
        accounts.verifyPassword(userId, body.password());
    }
}
