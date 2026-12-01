package com.foodorder.marketing.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.marketing.dto.AdminCouponQueryDTO;
import com.foodorder.marketing.dto.CouponSaveDTO;
import com.foodorder.marketing.dto.UserCouponQueryDTO;
import com.foodorder.marketing.dto.CouponSnapshotUseDTO;
import com.foodorder.marketing.vo.CouponVO;
import com.foodorder.marketing.vo.MerchantPromotionSummaryVO;
import com.foodorder.marketing.vo.PromotionSnapshotVO;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public interface CouponService {
    int MAX_PROMOTION_SUMMARY_MERCHANTS = 100;

    void createCoupon(CouponSaveDTO dto);

    void updateCoupon(Long id, CouponSaveDTO dto);

    void deleteCoupon(Long id);

    Page<CouponVO> pageAdminCoupons(AdminCouponQueryDTO dto);

    Page<CouponVO> pageMerchantCoupons(Long userId, AdminCouponQueryDTO dto);

    void createMerchantCoupon(Long userId, CouponSaveDTO dto);

    void updateMerchantCoupon(Long userId, Long id, CouponSaveDTO dto);

    void deleteMerchantCoupon(Long userId, Long id);

    Page<CouponVO> pageAvailableCoupons(Long userId, UserCouponQueryDTO dto);

    Map<Long, MerchantPromotionSummaryVO> summarizeMerchantPromotions(List<Long> merchantIds);

    void receiveCoupon(Long userId, Long couponId);

    Page<CouponVO> pageMyCoupons(Long userId, UserCouponQueryDTO dto);

    List<CouponVO> listAvailableCoupons(Long userId, int limit);

    BigDecimal useCoupon(Long userId, Long couponId, Long orderId, BigDecimal orderAmount, Long merchantId);

    BigDecimal previewCoupon(Long userId, Long couponId, BigDecimal orderAmount, Long merchantId);

    PromotionSnapshotVO previewCouponSnapshot(Long userId, Long couponId, BigDecimal orderAmount, Long merchantId);

    PromotionSnapshotVO useCouponSnapshot(CouponSnapshotUseDTO dto);

    void restoreCoupon(Long userId, Long orderId);
}
