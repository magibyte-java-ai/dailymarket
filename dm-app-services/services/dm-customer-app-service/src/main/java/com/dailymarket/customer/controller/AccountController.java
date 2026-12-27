package com.dailymarket.customer.controller;

import com.dailymarket.customer.dto.AccountDtos.CardResponse;
import com.dailymarket.customer.dto.AccountDtos.ConsentsRequest;
import com.dailymarket.customer.dto.AccountDtos.Consents;
import com.dailymarket.customer.dto.AccountDtos.CookieRequest;
import com.dailymarket.customer.dto.AccountDtos.CookieResponse;
import com.dailymarket.customer.dto.AccountDtos.DeleteAccountRequest;
import com.dailymarket.customer.dto.AccountDtos.DeleteAccountResponse;
import com.dailymarket.customer.dto.AccountDtos.EinvoiceRequest;
import com.dailymarket.customer.dto.AccountDtos.EinvoiceResponse;
import com.dailymarket.customer.dto.AccountDtos.ExportResponse;
import com.dailymarket.customer.dto.AccountDtos.MeResponse;
import com.dailymarket.customer.dto.AccountDtos.UpdateMeRequest;
import com.dailymarket.customer.service.AccountService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** account.* (except addresses): the shopper's own profile, privacy choices, cards, export and deletion. */
@RestController
public class AccountController {

    private final AccountService account;

    public AccountController(AccountService account) {
        this.account = account;
    }

    /** account.me */
    @GetMapping("/me")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ApiResponse<MeResponse> me(CurrentUser user) {
        return ApiResponse.of(account.me(user.requireCustomerId()));
    }

    /** account.update */
    @PatchMapping("/me")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ApiResponse<MeResponse> update(CurrentUser user, @Valid @RequestBody UpdateMeRequest req) {
        return ApiResponse.of(account.update(user.requireCustomerId(), req));
    }

    /** account.consents */
    @PutMapping("/me/consents")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ApiResponse<Consents> consents(CurrentUser user, @Valid @RequestBody ConsentsRequest req) {
        return ApiResponse.of(account.saveConsents(user.requireCustomerId(), req));
    }

    /** account.cookies: shopper (guest or customer); listed in dm.security.public-paths. */
    @PutMapping("/me/cookie-consent")
    public ApiResponse<CookieResponse> cookies(CurrentUser user,
                                               @RequestHeader(value = "X-Device-Id", required = false) UUID deviceId,
                                               @Valid @RequestBody CookieRequest req) {
        return ApiResponse.of(account.saveCookies(user, deviceId, req));
    }

    /** account.einvoiceProfile */
    @PutMapping("/me/einvoice-profile")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ApiResponse<EinvoiceResponse> einvoice(CurrentUser user, @Valid @RequestBody EinvoiceRequest req) {
        return ApiResponse.of(account.saveEinvoice(user.requireCustomerId(), req));
    }

    /** account.cards */
    @GetMapping("/me/cards")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ApiResponse<List<CardResponse>> cards(CurrentUser user) {
        return ApiResponse.of(account.cards(user.requireCustomerId()));
    }

    /** account.removeCard */
    @DeleteMapping("/me/cards/{id}")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ResponseEntity<Void> removeCard(CurrentUser user, @PathVariable String id) {
        account.removeCard(user.requireCustomerId(), id);
        return ResponseEntity.noContent().build();
    }

    /** account.export */
    @GetMapping("/me/export")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ApiResponse<ExportResponse> export(CurrentUser user) {
        return ApiResponse.of(account.export(user.requireCustomerId()));
    }

    /** account.delete: 202 (other services anonymise asynchronously from CustomerDeletedEvent). */
    @DeleteMapping("/me")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ResponseEntity<ApiResponse<DeleteAccountResponse>> delete(CurrentUser user,
                                                                     @Valid @RequestBody(required = false) DeleteAccountRequest req) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.of(account.delete(user.requireCustomerId(), req)));
    }
}
