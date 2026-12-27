package com.dailymarket.review.controller;

import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.security.Roles;
import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.review.dto.ReviewDtos.CommentRequest;
import com.dailymarket.review.dto.ReviewDtos.CommentView;
import com.dailymarket.review.dto.ReviewDtos.CreateReviewRequest;
import com.dailymarket.review.dto.ReviewDtos.HelpfulResult;
import com.dailymarket.review.dto.ReviewDtos.PhotoUpload;
import com.dailymarket.review.dto.ReviewDtos.ProductReviews;
import com.dailymarket.review.dto.ReviewDtos.ReviewResult;
import com.dailymarket.review.dto.ReviewDtos.UpdateReviewRequest;
import com.dailymarket.review.service.PhotoService;
import com.dailymarket.review.service.ReviewService;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** catalog.reviews (public) and reviews.* (customer; helpful is shopper). */
@RestController
public class ReviewController {

    private final ReviewService reviews;
    private final PhotoService photos;

    public ReviewController(ReviewService reviews, PhotoService photos) {
        this.reviews = reviews;
        this.photos = photos;
    }

    @GetMapping("/products/{id}/reviews")
    public ResponseEntity<ApiResponse<ProductReviews>> list(@PathVariable("id") String slug,
                                                            @RequestParam(required = false) String sort,
                                                            @RequestParam(required = false) String stars,
                                                            @RequestParam(required = false, defaultValue = "false") boolean photos,
                                                            @RequestParam(required = false, defaultValue = "1") int page,
                                                            @RequestParam(required = false, defaultValue = "5") int pageSize,
                                                            @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
                                                            @RequestHeader(value = "X-Cart-Id", required = false) String cartId,
                                                            CurrentUser user) {
        String guest = guestId(deviceId, cartId);
        var result = reviews.productReviews(slug, sort, starsFilter(stars), photos, page, pageSize, user, guest);
        boolean personal = user.isAuthenticated() || guest != null;      // mine / votedHelpful
        return ResponseEntity.ok()
                .cacheControl(personal ? CacheControl.noStore()
                        : CacheControl.maxAge(java.time.Duration.ofSeconds(60)).cachePublic().staleWhileRevalidate(java.time.Duration.ofSeconds(300)))
                .body(new ApiResponse<>(result.body(), ApiResponse.PageMeta.of(result.page())));
    }

    @PostMapping("/products/{id}/reviews")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ResponseEntity<ApiResponse<ReviewResult>> create(@PathVariable("id") String slug, @Valid @RequestBody CreateReviewRequest body,
                                                            @RequestHeader(value = "Accept-Language", required = false) String language,
                                                            CurrentUser user) {
        ReviewResult result = reviews.create(slug, user, body, language);
        return ResponseEntity.created(URI.create("/reviews/" + result.review().id())).body(ApiResponse.of(result));
    }

    @PatchMapping("/reviews/{reviewId}")
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ApiResponse<ReviewResult> update(@PathVariable String reviewId, @Valid @RequestBody UpdateReviewRequest body, CurrentUser user) {
        return ApiResponse.of(reviews.update(reviewId, user, body));
    }

    @PostMapping(value = "/reviews/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(Roles.IS_CUSTOMER)
    public ResponseEntity<ApiResponse<PhotoUpload>> uploadPhoto(@RequestPart(value = "file", required = false) MultipartFile file) {
        PhotoUpload p = photos.upload("reviews", file);
        return ResponseEntity.created(URI.create(p.url())).body(ApiResponse.of(p));
    }

    @PostMapping("/reviews/{id}/helpful")
    public ApiResponse<HelpfulResult> helpful(@PathVariable String id,
                                              @RequestHeader(value = "X-Device-Id", required = false) String deviceId,
                                              @RequestHeader(value = "X-Cart-Id", required = false) String cartId,
                                              CurrentUser user) {
        return ApiResponse.of(reviews.helpful(id, user, guestId(deviceId, cartId)));
    }

    /** ?stars=1..5 filters; anything else (empty, "null", 0) means all stars, as in the mock. */
    static Integer starsFilter(String stars) {
        if (stars == null || stars.isBlank()) return null;
        try {
            int n = Integer.parseInt(stars.trim());
            return n >= 1 && n <= 5 ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Guests are told apart by the frontend's device id (X-Device-Id), else their cart id; at most 100 characters. */
    static String guestId(String deviceId, String cartId) {
        String id = deviceId != null && !deviceId.isBlank() ? deviceId.trim() : cartId != null && !cartId.isBlank() ? cartId.trim() : null;
        return id == null ? null : id.length() > 100 ? id.substring(0, 100) : id;
    }

    @PostMapping("/reviews/{id}/comments")
    @PreAuthorize(Roles.IS_AUTHENTICATED)
    public ResponseEntity<ApiResponse<CommentView>> comment(@PathVariable String id, @Valid @RequestBody CommentRequest body, CurrentUser user) {
        CommentView c = reviews.comment(id, user, body);
        return ResponseEntity.created(URI.create("/reviews/" + id + "/comments/" + c.id())).body(ApiResponse.of(c));
    }
}