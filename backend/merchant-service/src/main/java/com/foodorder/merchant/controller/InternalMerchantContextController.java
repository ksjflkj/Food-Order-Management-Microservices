package com.foodorder.merchant.controller;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.DashboardStatisticsService;
import com.foodorder.merchant.vo.AdminDashboardVO;
import com.foodorder.merchant.vo.MerchantStatisticsVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;
import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/internal/merchant/context")
public class InternalMerchantContextController {
    private final DashboardStatisticsService dashboardStatisticsService;

    public InternalMerchantContextController(DashboardStatisticsService dashboardStatisticsService) {
        this.dashboardStatisticsService = dashboardStatisticsService;
    }

    @GetMapping("/statistics")
    public Result<MerchantStatisticsVO> statistics(@RequestParam Long actorId) {
        return Result.success(dashboardStatisticsService.getMerchantStatistics(requireUserId(actorId)));
    }

    @GetMapping("/admin-dashboard")
    public Result<AdminDashboardVO> adminDashboard(
            @RequestParam Long actorId,
            @RequestParam String actorRole
    ) {
        requireAdmin(actorId, actorRole);
        return Result.success(dashboardStatisticsService.getAdminDashboard());
    }
}
