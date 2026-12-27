package com.dailymarket.review.controller;

import com.dailymarket.platform.web.ApiResponse;
import com.dailymarket.review.dto.ReviewDtos.ReviewView;
import com.dailymarket.review.dto.ReviewDtos.SummariesRequest;
import com.dailymarket.review.dto.ReviewDtos.SummaryView;
import com.dailymarket.review.service.ReviewService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Used by dm-catalog-app-service (GraphQL); shapes fixed by CONVENTIONS §4. */
@RestController
public class InternalReviewController {

    private final ReviewService reviews;

    public InternalReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    @PostMapping("/internal/reviews/summaries")
    public ApiResponse<List<SummaryView>> summaries(@Valid @RequestBody SummariesRequest body) {
        return ApiResponse.of(reviews.summaries(body.productIds()));
    }

    @GetMapping("/internal/products/{productId}/reviews")
    public ApiResponse<List<ReviewView>> latest(@PathVariable long productId, @RequestParam(defaultValue = "5") int limit) {
        return ApiResponse.of(reviews.latest(productId, limit));
    }
}