package com.foodorder.marketing.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.marketing.dto.AdminCouponQueryDTO;
import com.foodorder.marketing.dto.CouponSaveDTO;
import com.foodorder.marketing.service.CouponService;
import com.foodorder.marketing.vo.CouponVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/merchant/coupon")
public class MerchantCouponController {
    private static final String ROLE_MERCHANT = "MERCHANT";
    private static final String ROLE_USER = "USER";

    private final CouponService couponService;

    public MerchantCouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @GetMapping("/page")
    public Result<Page<CouponVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            AdminCouponQueryDTO dto
    ) {
        requireMerchant(userId, role);
        return Result.success(couponService.pageMerchantCoupons(userId, dto));
    }

    @PostMapping
    public Result<String> create(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody CouponSaveDTO dto
    ) {
        requireMerchant(userId, role);
        couponService.createMerchantCoupon(userId, dto);
        return Result.successMessage("优惠券创建成功");
    }

    @PutMapping("/{id}")
    public Result<String> update(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody CouponSaveDTO dto
    ) {
        requireMerchant(userId, role);
        couponService.updateMerchantCoupon(userId, id, dto);
        return Result.successMessage("优惠券更新成功");
    }

    @DeleteMapping("/{id}")
    public Result<String> delete(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id
    ) {
        requireMerchant(userId, role);
        couponService.deleteMerchantCoupon(userId, id);
        return Result.successMessage("优惠券删除成功");
    }

    private void requireMerchant(Long userId, String role) {
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (!ROLE_MERCHANT.equals(role) && !ROLE_USER.equals(role)) {
            throw new BusinessException("无权操作");
        }
    }
}
