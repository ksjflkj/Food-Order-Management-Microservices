package com.foodorder.review.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.review.dto.ReviewFollowUpDTO;
import com.foodorder.review.dto.ReviewSaveDTO;
import com.foodorder.review.dto.UserReviewQueryDTO;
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
@RequestMapping("/api/review")
public class ReviewController {
    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @PostMapping("/save")
    public Result<String> save(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody ReviewSaveDTO dto
    ) {
        reviewService.saveReview(requireUserId(userId), dto);
        return Result.successMessage("评价成功");
    }

    @GetMapping("/my")
    public Result<IPage<ReviewVO>> my(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            UserReviewQueryDTO dto
    ) {
        return Result.success(reviewService.pageMyReviews(requireUserId(userId), dto));
    }

    @GetMapping("/merchant/{merchantId}")
    public Result<List<ReviewVO>> getMerchantReviews(@PathVariable Long merchantId) {
        return Result.success(reviewService.listMerchantReviews(merchantId));
    }

    @PostMapping("/follow-up/{reviewId}")
    public Result<String> followUp(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long reviewId,
            @Valid @RequestBody ReviewFollowUpDTO body
    ) {
        reviewService.userFollowUp(requireUserId(userId), reviewId, body.getContent());
        return Result.successMessage("追评成功");
    }

}
