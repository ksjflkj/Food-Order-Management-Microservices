package com.foodorder.review.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.review.dto.AdminReviewQueryDTO;
import com.foodorder.review.dto.ReviewBlockDTO;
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

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/review")
public class AdminReviewController {
    private final ReviewService reviewService;

    public AdminReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping("/page")
    public Result<IPage<ReviewVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            AdminReviewQueryDTO dto
    ) {
        requireAdmin(userId, role);
        return Result.success(reviewService.pageAdminReviews(dto));
    }

    @PostMapping("/block/{reviewId}")
    public Result<String> block(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long reviewId,
            @Valid @RequestBody ReviewBlockDTO body
    ) {
        requireAdmin(userId, role);
        Integer status = body.getStatus();
        reviewService.blockReview(reviewId, status);
        return Result.successMessage(status != null && status == 1 ? "已取消屏蔽" : "已屏蔽");
    }
}
