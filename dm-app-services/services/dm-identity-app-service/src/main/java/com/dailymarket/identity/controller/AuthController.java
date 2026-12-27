package com.dailymarket.identity.controller;

import com.dailymarket.identity.dto.AuthDtos.LoginRequest;
import com.dailymarket.identity.dto.AuthDtos.LogoutRequest;
import com.dailymarket.identity.dto.AuthDtos.OtpRequest;
import com.dailymarket.identity.dto.AuthDtos.OtpSent;
import com.dailymarket.identity.dto.AuthDtos.OtpVerifyRequest;
import com.dailymarket.identity.dto.AuthDtos.PasswordResetRequest;
import com.dailymarket.identity.dto.AuthDtos.PasswordSetRequest;
import com.dailymarket.identity.dto.AuthDtos.RefreshRequest;
import com.dailymarket.identity.dto.AuthDtos.Sent;
import com.dailymarket.identity.dto.AuthDtos.Session;
import com.dailymarket.identity.dto.AuthDtos.SocialLoginRequest;
import com.dailymarket.identity.dto.AuthDtos.Updated;
import com.dailymarket.identity.service.AuthService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** auth.*: all public except logout. POST /auth/refresh is an addition (refresh-token rotation). */
@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public ApiResponse<Session> login(@Valid @RequestBody LoginRequest body,
                                      @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                                      @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String language) {
        return ApiResponse.of(auth.login(body, userAgent, language));
    }

    @PostMapping("/refresh")
    public ApiResponse<Session> refresh(@Valid @RequestBody RefreshRequest body,
                                        @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return ApiResponse.of(auth.refresh(body.refreshToken(), userAgent));
    }

    @PostMapping("/social/{provider}")
    public ApiResponse<Session> social(@PathVariable String provider, @Valid @RequestBody SocialLoginRequest body,
                                       @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                                       @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String language) {
        return ApiResponse.of(auth.social(provider, body, userAgent, language));
    }

    @PostMapping("/otp/request")
    public ApiResponse<OtpSent> otpRequest(@Valid @RequestBody OtpRequest body) {
        return ApiResponse.of(auth.requestOtp(body.phone()));
    }

    @PostMapping("/otp/verify")
    public ApiResponse<Session> otpVerify(@Valid @RequestBody OtpVerifyRequest body,
                                          @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                                          @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String language) {
        return ApiResponse.of(auth.verifyOtp(body, userAgent, language));
    }

    /** Public: with a valid token it logs the caller out; with only the refresh token it revokes that session. */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(CurrentUser user, @Valid @RequestBody(required = false) LogoutRequest body) {
        auth.logout(user, body == null ? null : body.refreshToken());
    }

    @PostMapping("/password/reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<Sent> passwordReset(@Valid @RequestBody PasswordResetRequest body) {
        auth.requestPasswordReset(body.email());
        return ApiResponse.of(new Sent(true));
    }

    @PostMapping("/password")
    public ApiResponse<Updated> passwordSet(@Valid @RequestBody PasswordSetRequest body) {
        auth.setPassword(body.resetToken(), body.password());
        return ApiResponse.of(new Updated(true));
    }
}
