package com.foodorder.merchant.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.DashboardStatisticsService;
import com.foodorder.merchant.vo.MerchantStatisticsVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/merchant/statistics")
public class MerchantStatisticsController {
    private final DashboardStatisticsService dashboardStatisticsService;

    public MerchantStatisticsController(DashboardStatisticsService dashboardStatisticsService) {
        this.dashboardStatisticsService = dashboardStatisticsService;
    }

    @GetMapping
    public Result<MerchantStatisticsVO> statistics(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        return Result.success(dashboardStatisticsService.getMerchantStatistics(userId));
    }
}
