package com.foodorder.order.service;

import com.foodorder.order.vo.InternalOrderAdminStatisticsVO;
import com.foodorder.order.vo.InternalMerchantOrderWorkloadVO;
import com.foodorder.order.vo.InternalOrderMerchantStatisticsVO;

import java.util.List;

public interface InternalOrderStatisticsService {
    InternalOrderAdminStatisticsVO getAdminStatistics();

    InternalOrderMerchantStatisticsVO getMerchantStatistics(List<Long> merchantIds);

    InternalMerchantOrderWorkloadVO getMerchantOrderWorkload(List<Long> merchantIds, Integer limit);
}
