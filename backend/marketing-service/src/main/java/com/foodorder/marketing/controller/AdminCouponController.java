package com.foodorder.marketing.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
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

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/coupon")
public class AdminCouponController {
    private final CouponService couponService;

    public AdminCouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @PostMapping
    public Result<String> create(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody CouponSaveDTO dto
    ) {
        requireAdmin(userId, role);
        couponService.createCoupon(dto);
        return Result.successMessage("优惠券创建成功");
    }

    @PutMapping("/{id}")
    public Result<String> update(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody CouponSaveDTO dto
    ) {
        requireAdmin(userId, role);
        couponService.updateCoupon(id, dto);
        return Result.successMessage("优惠券更新成功");
    }

    @DeleteMapping("/{id}")
    public Result<String> delete(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id
    ) {
        requireAdmin(userId, role);
        couponService.deleteCoupon(id);
        return Result.successMessage("优惠券删除成功");
    }

    @GetMapping("/page")
    public Result<Page<CouponVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            AdminCouponQueryDTO dto
    ) {
        requireAdmin(userId, role);
        return Result.success(couponService.pageAdminCoupons(dto));
    }
}
