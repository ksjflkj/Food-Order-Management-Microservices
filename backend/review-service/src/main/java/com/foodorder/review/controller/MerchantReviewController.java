package com.foodorder.review.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.review.dto.MerchantReviewReplyDTO;
import com.foodorder.review.service.ReviewService;
import com.foodorder.review.vo.ReviewVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

import java.util.List;
@RestController
@RequestMapping("/api/merchant/review")
public class MerchantReviewController {
    private final ReviewService reviewService;

    public MerchantReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/list/{merchantId}")
    public Result<List<ReviewVO>> listReviews(@PathVariable Long merchantId) {
        return Result.success(reviewService.listMerchantReviews(merchantId));
    }

    @PostMapping("/reply/{reviewId}")
    public Result<String> reply(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long reviewId,
            @Valid @RequestBody MerchantReviewReplyDTO body
    ) {
        reviewService.merchantReply(requireUserId(userId), reviewId, body.getReply());
        return Result.successMessage("回复成功");
    }

}
