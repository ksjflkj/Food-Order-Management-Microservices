package com.foodorder.review.controller;

import com.foodorder.common.result.Result;
import com.foodorder.review.service.ReviewService;
import com.foodorder.review.vo.AssistantReviewVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/review/context")
public class InternalReviewContextController {
    private final ReviewService reviewService;

    public InternalReviewContextController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/merchants/{merchantId}/reviews")
    public Result<List<AssistantReviewVO>> merchantReviews(@PathVariable Long merchantId) {
        return Result.success(reviewService.listAssistantMerchantReviews(merchantId, 10).stream()
                .map(AssistantReviewVO::from)
                .toList());
    }
}
