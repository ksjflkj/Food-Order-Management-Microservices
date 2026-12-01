package com.foodorder.merchant.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.AdminMerchantQueryDTO;
import com.foodorder.merchant.dto.MerchantAuditDTO;
import com.foodorder.merchant.dto.MerchantStatusDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.service.AdminMerchantService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/merchant")
public class AdminMerchantController {
    private final AdminMerchantService adminMerchantService;

    public AdminMerchantController(AdminMerchantService adminMerchantService) {
        this.adminMerchantService = adminMerchantService;
    }

    @GetMapping("/page")
    public Result<Page<Merchant>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            AdminMerchantQueryDTO queryDTO
    ) {
        requireAdmin(userId, role);
        return Result.success(adminMerchantService.pageMerchants(queryDTO));
    }

    @PostMapping("/audit")
    public Result<String> audit(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody MerchantAuditDTO dto
    ) {
        requireAdmin(userId, role);
        adminMerchantService.auditMerchant(dto);
        return Result.successMessage("审核成功");
    }

    @PostMapping("/status")
    public Result<String> updateStatus(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody MerchantStatusDTO dto
    ) {
        requireAdmin(userId, role);
        adminMerchantService.updateMerchantStatus(dto);
        return Result.successMessage("状态更新成功");
    }
}
