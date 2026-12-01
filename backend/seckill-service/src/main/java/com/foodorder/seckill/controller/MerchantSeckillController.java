package com.foodorder.seckill.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.seckill.dto.SeckillActivityQueryDTO;
import com.foodorder.seckill.dto.SeckillActivitySaveDTO;
import com.foodorder.seckill.dto.SeckillTransitionDTO;
import com.foodorder.seckill.service.SeckillActivityService;
import com.foodorder.seckill.vo.SeckillActivityVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/seckill/merchant/activities")
public class MerchantSeckillController {
    private final SeckillActivityService activityService;

    public MerchantSeckillController(SeckillActivityService activityService) {
        this.activityService = activityService;
    }

    @GetMapping
    public Result<Page<SeckillActivityVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid SeckillActivityQueryDTO query) {
        requireMerchant(userId, role);
        return Result.success(activityService.pageMerchant(userId, query));
    }

    @GetMapping("/{id}")
    public Result<SeckillActivityVO> detail(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id) {
        requireMerchant(userId, role);
        return Result.success(activityService.merchantDetail(userId, id));
    }

    @PostMapping
    public Result<Long> createDraft(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody SeckillActivitySaveDTO dto) {
        requireMerchant(userId, role);
        return Result.success(activityService.createDraft(userId, dto));
    }

    @PutMapping("/{id}")
    public Result<String> updateDraft(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody SeckillActivitySaveDTO dto) {
        requireMerchant(userId, role);
        activityService.updateDraft(userId, id, dto);
        return Result.successMessage("秒杀活动已更新");
    }

    @PostMapping("/{id}/submit")
    public Result<String> submit(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody SeckillTransitionDTO dto) {
        requireMerchant(userId, role);
        activityService.submit(userId, id, dto.getVersion());
        return Result.successMessage("已提交平台审核");
    }

    @PostMapping("/{id}/withdraw")
    public Result<String> withdraw(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody SeckillTransitionDTO dto) {
        requireMerchant(userId, role);
        activityService.withdraw(userId, id, dto.getVersion());
        return Result.successMessage("已撤回审核");
    }

    @PostMapping("/{id}/cancel")
    public Result<String> cancel(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody SeckillTransitionDTO dto) {
        requireMerchant(userId, role);
        activityService.cancel(userId, id, dto.getVersion());
        return Result.successMessage("活动已取消");
    }

    private static void requireMerchant(Long userId, String role) {
        if (userId == null) throw new BusinessException(401, "用户未登录");
        if (!"USER".equals(role) && !"MERCHANT".equals(role)) throw new BusinessException(403, "无权操作");
    }
}
