package com.foodorder.merchant.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.MerchantSaveDTO;
import com.foodorder.merchant.vo.MerchantManageVO;
import com.foodorder.merchant.service.MerchantManageService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

import java.util.List;

@RestController
@RequestMapping("/api/merchant")
public class MerchantManageController {
    private final MerchantManageService merchantManageService;

    public MerchantManageController(MerchantManageService merchantManageService) {
        this.merchantManageService = merchantManageService;
    }

    @GetMapping("/my")
    public Result<List<MerchantManageVO>> my(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(merchantManageService.listApprovedMerchants(requireUserId(userId)));
    }

    @GetMapping("/my/all")
    public Result<List<MerchantManageVO>> myAll(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(merchantManageService.listAllMerchants(requireUserId(userId)));
    }

    @PostMapping("/apply")
    public Result<String> apply(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody MerchantSaveDTO dto
    ) {
        merchantManageService.apply(requireUserId(userId), dto);
        return Result.successMessage("申请提交成功");
    }

    @PutMapping("/dish/update-merchant")
    public Result<String> update(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody MerchantSaveDTO dto
    ) {
        merchantManageService.updateOwnMerchant(requireUserId(userId), dto);
        return Result.successMessage("更新成功");
    }

    @PostMapping("/dish/{merchantId}/toggle-open")
    public Result<String> toggleOpen(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long merchantId,
            @RequestParam boolean open
    ) {
        merchantManageService.toggleOpen(requireUserId(userId), merchantId, open);
        return Result.successMessage(open ? "店铺已开始营业" : "店铺已打烊");
    }

}
