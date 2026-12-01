package com.foodorder.marketing.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.marketing.dto.UserCouponQueryDTO;
import com.foodorder.marketing.service.CouponService;
import com.foodorder.marketing.vo.CouponVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/coupon")
public class CouponController {
    private final CouponService couponService;

    public CouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @GetMapping("/available")
    public Result<Page<CouponVO>> available(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            UserCouponQueryDTO dto
    ) {
        return Result.success(couponService.pageAvailableCoupons(requireUserId(userId), dto));
    }

    @GetMapping("/merchant/{merchantId}/available")
    public Result<Page<CouponVO>> merchantAvailable(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long merchantId,
            UserCouponQueryDTO dto
    ) {
        UserCouponQueryDTO safeDto = dto == null ? new UserCouponQueryDTO() : dto;
        safeDto.setMerchantId(merchantId);
        // 店铺优惠区只展示店铺专属券，平台通用券仍在领券中心提供。
        safeDto.setMerchantOnly(true);
        return Result.success(couponService.pageAvailableCoupons(requireUserId(userId), safeDto));
    }

    @PostMapping("/receive/{id}")
    public Result<String> receive(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        couponService.receiveCoupon(requireUserId(userId), id);
        return Result.successMessage("领取成功");
    }

    @GetMapping("/my")
    public Result<Page<CouponVO>> my(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            UserCouponQueryDTO dto
    ) {
        return Result.success(couponService.pageMyCoupons(requireUserId(userId), dto));
    }

}
