package com.foodorder.marketing.controller;

import com.foodorder.common.result.Result;
import com.foodorder.marketing.service.ActivityService;
import com.foodorder.marketing.vo.ActivityVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/activity")
public class ActivityController {
    private final ActivityService activityService;

    public ActivityController(ActivityService activityService) {
        this.activityService = activityService;
    }

    @GetMapping("/active")
    public Result<List<ActivityVO>> active(@RequestParam(required = false) Long merchantId) {
        return Result.success(activityService.getActiveActivities(merchantId));
    }

    @GetMapping("/calculate")
    public Result<BigDecimal> calculate(
            @RequestParam BigDecimal amount,
            @RequestParam(required = false) Long merchantId
    ) {
        return Result.success(activityService.calculateDiscount(amount, merchantId));
    }
}
