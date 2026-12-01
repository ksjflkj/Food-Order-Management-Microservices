package com.foodorder.marketing.controller;

import com.foodorder.common.result.Result;
import com.foodorder.marketing.service.ActivityService;
import com.foodorder.marketing.vo.PromotionSnapshotVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/internal/marketing/activity")
public class InternalActivityController {
    private final ActivityService activityService;

    public InternalActivityController(ActivityService activityService) {
        this.activityService = activityService;
    }

    @GetMapping("/calculate")
    public Result<BigDecimal> calculate(
            @RequestParam BigDecimal amount,
            @RequestParam Long merchantId
    ) {
        return Result.success(activityService.calculateDiscount(amount, merchantId));
    }

    @GetMapping("/snapshot")
    public Result<PromotionSnapshotVO> snapshot(@RequestParam BigDecimal amount, @RequestParam Long merchantId) {
        return Result.success(activityService.calculateDiscountSnapshot(amount, merchantId));
    }
}
