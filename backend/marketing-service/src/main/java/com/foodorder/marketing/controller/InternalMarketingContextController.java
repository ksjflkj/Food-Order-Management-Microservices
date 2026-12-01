package com.foodorder.marketing.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.marketing.dto.UserCouponQueryDTO;
import com.foodorder.marketing.service.ActivityService;
import com.foodorder.marketing.service.CouponService;
import com.foodorder.marketing.vo.ActivityVO;
import com.foodorder.marketing.vo.CouponVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/marketing/context")
public class InternalMarketingContextController {
    private final CouponService couponService;
    private final ActivityService activityService;

    public InternalMarketingContextController(CouponService couponService, ActivityService activityService) {
        this.couponService = couponService;
        this.activityService = activityService;
    }

    @GetMapping("/coupons")
    public Result<Page<CouponVO>> coupons(
            @RequestParam Long actorId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long current,
            @RequestParam(required = false) Long size
    ) {
        if (actorId == null) {
            throw new BusinessException("用户未登录");
        }
        UserCouponQueryDTO query = new UserCouponQueryDTO();
        query.setStatus(status);
        query.setCurrent(current);
        query.setSize(size);
        return Result.success(couponService.pageMyCoupons(actorId, query));
    }

    @GetMapping("/activities")
    public Result<List<ActivityVO>> activities(
            @RequestParam(required = false) Long merchantId
    ) {
        return Result.success(activityService.getActiveActivities(merchantId));
    }
}
