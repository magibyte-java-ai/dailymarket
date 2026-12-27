package com.dailymarket.notification.controller;

import com.dailymarket.notification.dto.NotificationDtos.SendRequest;
import com.dailymarket.notification.dto.NotificationDtos.SendResult;
import com.dailymarket.notification.service.NotificationService;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * notifications.send: POST /internal/notifications. It lives under /internal (never routed by the gateway) but the API
 * spec makes it an admin endpoint, so it also needs an ADMIN token.
 */
@RestController
@PreAuthorize(Roles.IS_ADMIN)
public class InternalNotificationController {

    private final NotificationService notifications;

    public InternalNotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    /** Like the web app: Marketing &gt; Send notification needs the "marketing" permission (or "*"). */
    @PostMapping("/internal/notifications")
    @PreAuthorize("hasRole('ADMIN') and (hasAuthority('marketing') or hasAuthority('*'))")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<SendResult> send(@Valid @RequestBody SendRequest body) {
        return ApiResponse.of(notifications.send(body));
    }
}
