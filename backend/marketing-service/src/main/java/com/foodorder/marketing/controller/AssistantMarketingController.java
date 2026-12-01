package com.foodorder.marketing.controller;

import com.foodorder.common.result.Result;
import com.foodorder.marketing.service.ActivityService;
import com.foodorder.marketing.service.CouponService;
import com.foodorder.marketing.vo.AssistantActivityVO;
import com.foodorder.marketing.vo.AssistantCouponVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/marketing/assistant")
public class AssistantMarketingController {
    private final CouponService couponService;
    private final ActivityService activityService;

    public AssistantMarketingController(CouponService couponService, ActivityService activityService) {
        this.couponService = couponService;
        this.activityService = activityService;
    }

    @GetMapping("/users/{userId}/coupons")
    public Result<List<AssistantCouponVO>> coupons(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "5") Integer limit
    ) {
        int safeLimit = safeLimit(limit);
        List<AssistantCouponVO> coupons = couponService.listAvailableCoupons(userId, safeLimit).stream()
                .map(AssistantCouponVO::from)
                .toList();
        return Result.success(coupons);
    }

    @GetMapping("/activities")
    public Result<List<AssistantActivityVO>> activities(
            @RequestParam(required = false) Long merchantId,
            @RequestParam(defaultValue = "5") Integer limit
    ) {
        int safeLimit = safeLimit(limit);
        List<AssistantActivityVO> activities = activityService.getActiveActivities(merchantId).stream()
                .limit(safeLimit)
                .map(AssistantActivityVO::from)
                .toList();
        return Result.success(activities);
    }

    private static int safeLimit(Integer limit) {
        return limit == null ? 5 : Math.max(1, Math.min(limit, 10));
    }
}
