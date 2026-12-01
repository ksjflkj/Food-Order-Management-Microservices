package com.foodorder.marketing.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.marketing.dto.ActivitySaveDTO;
import com.foodorder.marketing.dto.AdminActivityQueryDTO;
import com.foodorder.marketing.service.ActivityService;
import com.foodorder.marketing.vo.ActivityVO;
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
@RequestMapping("/api/merchant/activity")
public class MerchantActivityController {
    private static final String ROLE_MERCHANT = "MERCHANT";
    private static final String ROLE_USER = "USER";

    private final ActivityService activityService;

    public MerchantActivityController(ActivityService activityService) {
        this.activityService = activityService;
    }

    @GetMapping("/page")
    public Result<Page<ActivityVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            AdminActivityQueryDTO dto
    ) {
        requireMerchant(userId, role);
        return Result.success(activityService.pageMerchantActivities(userId, dto));
    }

    @PostMapping
    public Result<String> create(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody ActivitySaveDTO dto
    ) {
        requireMerchant(userId, role);
        activityService.createMerchantActivity(userId, dto);
        return Result.successMessage("活动创建成功");
    }

    @PutMapping("/{id}")
    public Result<String> update(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody ActivitySaveDTO dto
    ) {
        requireMerchant(userId, role);
        activityService.updateMerchantActivity(userId, id, dto);
        return Result.successMessage("活动更新成功");
    }

    @DeleteMapping("/{id}")
    public Result<String> delete(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id
    ) {
        requireMerchant(userId, role);
        activityService.deleteMerchantActivity(userId, id);
        return Result.successMessage("活动删除成功");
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
