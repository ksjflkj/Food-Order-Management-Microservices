package com.foodorder.order.client;

import com.foodorder.common.result.Result;
import com.foodorder.order.client.dto.PromotionSnapshotDTO;
import com.foodorder.order.client.dto.CouponSnapshotUseDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;

import java.math.BigDecimal;

@FeignClient(name = "marketing-service")
public interface MarketingInternalClient {
    @PostMapping("/internal/marketing/points/v2/order-reward")
    Result<String> grantOrderRewardV2(@RequestBody com.foodorder.order.client.dto.PointOrderRewardV2DTO dto);

    @PostMapping("/internal/marketing/points/v2/refund-deduct")
    Result<String> deductRefundedOrderPointsV2(@RequestBody com.foodorder.order.client.dto.PointRefundV2DTO dto);

    @PostMapping("/internal/marketing/coupon/use-snapshot")
    Result<PromotionSnapshotDTO> useCouponSnapshot(@RequestBody CouponSnapshotUseDTO request);

    @GetMapping("/internal/marketing/activity/snapshot")
    Result<PromotionSnapshotDTO> activitySnapshot(@RequestParam("amount") BigDecimal amount,
                                                  @RequestParam("merchantId") Long merchantId);

    @GetMapping("/internal/marketing/coupon/preview-snapshot")
    Result<PromotionSnapshotDTO> couponSnapshot(@RequestParam("userId") Long userId, @RequestParam("couponId") Long couponId,
                                                @RequestParam("orderAmount") BigDecimal amount, @RequestParam("merchantId") Long merchantId);

    @GetMapping("/internal/marketing/activity/calculate")
    Result<BigDecimal> calculateActivityDiscount(
            @RequestParam("amount") BigDecimal amount,
            @RequestParam("merchantId") Long merchantId
    );

    @PostMapping("/internal/marketing/coupon/use")
    Result<BigDecimal> useCoupon(
            @RequestParam("userId") Long userId,
            @RequestParam("couponId") Long couponId,
            @RequestParam("orderId") Long orderId,
            @RequestParam("orderAmount") BigDecimal orderAmount,
            @RequestParam("merchantId") Long merchantId
    );

    @GetMapping("/internal/marketing/coupon/preview")
    Result<BigDecimal> previewCoupon(
            @RequestParam("userId") Long userId,
            @RequestParam("couponId") Long couponId,
            @RequestParam("orderAmount") BigDecimal orderAmount,
            @RequestParam("merchantId") Long merchantId
    );

    @PostMapping("/internal/marketing/coupon/restore")
    Result<String> restoreCoupon(
            @RequestParam("userId") Long userId,
            @RequestParam("orderId") Long orderId
    );

    @PostMapping("/internal/marketing/points/order-reward")
    Result<String> grantOrderReward(
            @RequestParam("userId") Long userId,
            @RequestParam("orderId") Long orderId,
            @RequestParam("paidAmount") BigDecimal paidAmount
    );

    @PostMapping("/internal/marketing/points/refund-deduct")
    Result<String> deductRefundedOrderPoints(
            @RequestParam("userId") Long userId,
            @RequestParam("orderId") Long orderId
    );
}
