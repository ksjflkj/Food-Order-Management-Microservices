package com.foodorder.marketing.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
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

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/activity")
public class AdminActivityController {
    private final ActivityService activityService;

    public AdminActivityController(ActivityService activityService) {
        this.activityService = activityService;
    }

    @PostMapping
    public Result<String> create(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody ActivitySaveDTO dto
    ) {
        requireAdmin(userId, role);
        activityService.createActivity(dto);
        return Result.successMessage("活动创建成功");
    }

    @PutMapping("/{id}")
    public Result<String> update(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody ActivitySaveDTO dto
    ) {
        requireAdmin(userId, role);
        activityService.updateActivity(id, dto);
        return Result.successMessage("活动更新成功");
    }

    @DeleteMapping("/{id}")
    public Result<String> delete(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id
    ) {
        requireAdmin(userId, role);
        activityService.deleteActivity(id);
        return Result.successMessage("活动删除成功");
    }

    @GetMapping("/page")
    public Result<Page<ActivityVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            AdminActivityQueryDTO dto
    ) {
        requireAdmin(userId, role);
        return Result.success(activityService.pageAdminActivities(dto));
    }
}
