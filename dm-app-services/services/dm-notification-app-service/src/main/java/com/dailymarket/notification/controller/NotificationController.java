package com.dailymarket.notification.controller;

import com.dailymarket.notification.dto.NotificationDtos.MarkReadRequest;
import com.dailymarket.notification.dto.NotificationDtos.NotificationPage;
import com.dailymarket.notification.dto.NotificationDtos.PreferencesRequest;
import com.dailymarket.notification.dto.NotificationDtos.Saved;
import com.dailymarket.notification.dto.NotificationDtos.UnreadCount;
import com.dailymarket.notification.service.NotificationService;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.PageQuery;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** notifications.list / read / prefs: the logged-in shopper's own notifications. */
@RestController
@PreAuthorize(Roles.IS_CUSTOMER)
public class NotificationController {

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/me/notifications")
    public NotificationPage list(CurrentUser user, @RequestParam(required = false) Boolean unread, @ModelAttribute PageQuery page) {
        return notifications.list(user.requireCustomerId(), Boolean.TRUE.equals(unread), page);
    }

    @PostMapping("/me/notifications/read")
    public ApiResponse<UnreadCount> read(CurrentUser user, @Valid @RequestBody MarkReadRequest body) {
        if (!Boolean.TRUE.equals(body.all()) && (body.ids() == null || body.ids().isEmpty())) {
            throw ApiException.validation("ids", "Choose which notifications to mark as read");
        }
        return ApiResponse.of(new UnreadCount(notifications.markRead(user.requireCustomerId(), body)));
    }

    @PutMapping("/me/notification-preferences")
    public ApiResponse<Saved> preferences(CurrentUser user, @Valid @RequestBody PreferencesRequest body) {
        return ApiResponse.of(new Saved(true, notifications.savePreferences(user.requireCustomerId(), body)));
    }
}
