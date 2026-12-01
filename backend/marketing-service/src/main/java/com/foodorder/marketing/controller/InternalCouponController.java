package com.foodorder.marketing.controller;

import com.foodorder.common.result.Result;
import com.foodorder.marketing.service.CouponService;
import com.foodorder.marketing.vo.PromotionSnapshotVO;
import com.foodorder.marketing.dto.CouponSnapshotUseDTO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/internal/marketing/coupon")
public class InternalCouponController {
    private final CouponService couponService;

    public InternalCouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @GetMapping("/preview")
    public Result<BigDecimal> previewCoupon(
            @RequestParam("userId") Long userId,
            @RequestParam("couponId") Long couponId,
            @RequestParam("orderAmount") BigDecimal orderAmount,
            @RequestParam("merchantId") Long merchantId
    ) {
        return Result.success(couponService.previewCoupon(userId, couponId, orderAmount, merchantId));
    }

    @PostMapping("/use")
    public Result<BigDecimal> useCoupon(
            @RequestParam("userId") Long userId,
            @RequestParam("couponId") Long couponId,
            @RequestParam("orderId") Long orderId,
            @RequestParam("orderAmount") BigDecimal orderAmount,
            @RequestParam(value = "merchantId", required = false) Long merchantId
    ) {
        return Result.success(couponService.useCoupon(userId, couponId, orderId, orderAmount, merchantId));
    }

    @GetMapping("/preview-snapshot")
    public Result<PromotionSnapshotVO> previewSnapshot(@RequestParam Long userId, @RequestParam Long couponId,
                                                      @RequestParam BigDecimal orderAmount, @RequestParam Long merchantId) {
        return Result.success(couponService.previewCouponSnapshot(userId, couponId, orderAmount, merchantId));
    }

    @PostMapping("/use-snapshot")
    public Result<PromotionSnapshotVO> useSnapshot(@Valid @RequestBody CouponSnapshotUseDTO dto) {
        return Result.success(couponService.useCouponSnapshot(dto));
    }

    @PostMapping("/restore")
    public Result<String> restoreCoupon(
            @RequestParam("userId") Long userId,
            @RequestParam("orderId") Long orderId
    ) {
        couponService.restoreCoupon(userId, orderId);
        return Result.successMessage("退回优惠券成功");
    }
}
