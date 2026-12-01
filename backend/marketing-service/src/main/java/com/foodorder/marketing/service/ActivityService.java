package com.foodorder.marketing.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.marketing.dto.ActivitySaveDTO;
import com.foodorder.marketing.dto.AdminActivityQueryDTO;
import com.foodorder.marketing.vo.ActivityVO;
import com.foodorder.marketing.vo.PromotionSnapshotVO;

import java.math.BigDecimal;
import java.util.List;

public interface ActivityService {
    void createActivity(ActivitySaveDTO dto);

    void updateActivity(Long id, ActivitySaveDTO dto);

    void deleteActivity(Long id);

    Page<ActivityVO> pageAdminActivities(AdminActivityQueryDTO dto);

    Page<ActivityVO> pageMerchantActivities(Long userId, AdminActivityQueryDTO dto);

    void createMerchantActivity(Long userId, ActivitySaveDTO dto);

    void updateMerchantActivity(Long userId, Long id, ActivitySaveDTO dto);

    void deleteMerchantActivity(Long userId, Long id);

    List<ActivityVO> getActiveActivities(Long merchantId);

    BigDecimal calculateDiscount(BigDecimal orderAmount, Long merchantId);

    PromotionSnapshotVO calculateDiscountSnapshot(BigDecimal orderAmount, Long merchantId);
}
