package com.foodorder.seckill.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.dto.SeckillActivityQueryDTO;
import com.foodorder.seckill.dto.SeckillReviewDTO;
import com.foodorder.seckill.service.SeckillActivityService;
import com.foodorder.seckill.vo.SeckillActivityVO;
import jakarta.validation.Valid;
import jakarta.validation.groups.Default;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.validation.annotation.Validated;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/seckill/admin")
public class AdminSeckillController {
    private final SeckillActivityService activityService;

    public AdminSeckillController(SeckillActivityService activityService) {
        this.activityService = activityService;
    }

    @GetMapping("/activities")
    public Result<Page<SeckillActivityVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid SeckillActivityQueryDTO query) {
        requireAdmin(userId, role);
        return Result.success(activityService.pageAdmin(query));
    }

    @GetMapping("/activities/{id}")
    public Result<SeckillActivityVO> detail(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id) {
        requireAdmin(userId, role);
        return Result.success(activityService.adminDetail(id));
    }

    @PostMapping("/activities/{id}/approve")
    public Result<String> approve(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody SeckillReviewDTO dto) {
        requireAdmin(userId, role);
        activityService.approve(userId, id, dto.getVersion(), dto.getReason());
        return Result.successMessage("审核通过");
    }

    @PostMapping("/activities/{id}/reject")
    public Result<String> reject(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Validated({Default.class, SeckillReviewDTO.RequiredReason.class}) @RequestBody SeckillReviewDTO dto) {
        requireAdmin(userId, role);
        activityService.reject(userId, id, dto.getVersion(), dto.getReason());
        return Result.successMessage("已驳回");
    }

    @PostMapping("/activities/{id}/terminate")
    public Result<String> terminate(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Validated({Default.class, SeckillReviewDTO.RequiredReason.class}) @RequestBody SeckillReviewDTO dto) {
        requireAdmin(userId, role);
        activityService.terminate(userId, id, dto.getVersion(), dto.getReason());
        return Result.successMessage("活动已紧急终止");
    }
}
