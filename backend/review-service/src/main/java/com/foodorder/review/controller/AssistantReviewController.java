package com.foodorder.review.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.review.dto.MerchantReviewIssue;
import com.foodorder.review.service.ReviewService;
import com.foodorder.review.vo.AssistantReviewVO;
import com.foodorder.review.vo.MerchantReviewInsightsVO;
import com.foodorder.review.vo.MerchantReviewReplyDraftContextVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.HttpStatus;

import java.util.List;

@RestController
@RequestMapping("/internal/review/assistant")
public class AssistantReviewController {
    private final ReviewService reviewService;

    public AssistantReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/merchants/{merchantId}")
    public Result<List<AssistantReviewVO>> merchantReviews(
            @PathVariable Long merchantId,
            @RequestParam(defaultValue = "5") Integer limit
    ) {
        int safeLimit = limit == null ? 5 : Math.max(1, Math.min(limit, 10));
        List<AssistantReviewVO> reviews = reviewService.listAssistantMerchantReviews(merchantId, safeLimit).stream()
                .map(AssistantReviewVO::from)
                .toList();
        return Result.success(reviews);
    }

    @GetMapping("/merchants/insights")
    public Result<MerchantReviewInsightsVO> merchantInsights(
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) Long merchantId,
            @RequestParam(defaultValue = "30") Integer days,
            @RequestParam(defaultValue = "ALL") String issue,
            @RequestParam(defaultValue = "10") Integer limit
    ) {
        return Result.success(reviewService.getAssistantMerchantInsights(
                actorId, merchantId, days, parseIssue(issue), limit
        ));
    }

    @GetMapping("/merchants/reviews/{reviewId}/reply-draft-context")
    public Result<MerchantReviewReplyDraftContextVO> replyDraftContext(
            @PathVariable Long reviewId,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) Long merchantId
    ) {
        return Result.success(reviewService.getAssistantReplyDraftContext(actorId, merchantId, reviewId));
    }

    private MerchantReviewIssue parseIssue(String issue) {
        try {
            return MerchantReviewIssue.valueOf(issue);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessException("issue仅支持ALL、LOW_RATING、PENDING_REPLY或FOLLOW_UP");
        }
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Result<String> invalidParameterType() {
        return Result.fail("参数格式错误");
    }
}
