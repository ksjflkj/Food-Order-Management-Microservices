package com.foodorder.merchant.service;

import com.foodorder.merchant.vo.AdminDashboardVO;
import com.foodorder.merchant.vo.MerchantStatisticsVO;

public interface DashboardStatisticsService {
    AdminDashboardVO getAdminDashboard();

    MerchantStatisticsVO getMerchantStatistics(Long userId);
}
