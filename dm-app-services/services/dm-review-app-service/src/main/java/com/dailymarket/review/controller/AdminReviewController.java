package com.dailymarket.review.controller;

import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.platform.web.PageQuery;
import com.dailymarket.review.dto.ReviewDtos.AdminReviewView;
import com.dailymarket.review.dto.ReviewDtos.AdminReviewsPage;
import com.dailymarket.review.dto.ReviewDtos.AdminStatusRequest;
import com.dailymarket.review.dto.ReviewDtos.ReplyRequest;
import com.dailymarket.review.service.AdminReviewService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** admin.reviews.*: staff with the "customers" permission (Admin › Reviews is under RequirePerm perm="customers"). */
@RestController
@PreAuthorize(AdminReviewController.CAN_MODERATE)
public class AdminReviewController {

    static final String CAN_MODERATE = "hasRole('ADMIN') and (hasAuthority('customers') or hasAuthority('*'))";

    private final AdminReviewService admin;

    public AdminReviewController(AdminReviewService admin) {
        this.admin = admin;
    }

    /** { data: AdminReview[], meta: { page, pageSize, total, counts } }. */
    @GetMapping("/admin/reviews")
    public AdminReviewsPage list(@RequestParam(required = false) String show, @RequestParam(required = false) String q,
                                 @RequestParam(required = false) String rating, @RequestParam(required = false) String productId,
                                 @ModelAttribute PageQuery page) {
        return admin.list(show, q, ratingFilter(rating), productId, page);
    }

    static Integer ratingFilter(String rating) {
        if (rating == null || rating.isBlank()) return null;
        try {
            int n = Integer.parseInt(rating.trim());
            return n >= 1 && n <= 5 ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @PatchMapping("/admin/reviews/{id}")
    public ApiResponse<AdminReviewView> update(@PathVariable String id, @Valid @RequestBody AdminStatusRequest body) {
        return ApiResponse.of(admin.updateStatus(id, body.status()));
    }

    @PutMapping("/admin/reviews/{id}/reply")
    public ApiResponse<AdminReviewView> reply(@PathVariable String id, @Valid @RequestBody ReplyRequest body, CurrentUser user) {
        return ApiResponse.of(admin.reply(id, body.text(), user));
    }

    @DeleteMapping("/admin/reviews/{id}")
    public ResponseEntity<Void> delete(@PathVariable String id) {
        admin.delete(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/admin/reviews/{id}/comments/{commentId}")
    public ResponseEntity<Void> deleteComment(@PathVariable String id, @PathVariable String commentId) {
        admin.deleteComment(id, commentId);
        return ResponseEntity.noContent().build();
    }
}