package com.foodorder.marketing.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.marketing.dto.PointExchangeItemQueryDTO;
import com.foodorder.marketing.dto.PointExchangeItemSaveDTO;
import com.foodorder.marketing.service.PointService;
import com.foodorder.marketing.vo.PointExchangeItemVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/points")
public class AdminPointController {
    private final PointService pointService;

    public AdminPointController(PointService pointService) {
        this.pointService = pointService;
    }

    @GetMapping("/exchange/items")
    public Result<Page<PointExchangeItemVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            PointExchangeItemQueryDTO dto
    ) {
        requireAdmin(userId, role);
        return Result.success(pointService.pageAdminExchangeItems(dto));
    }

    @PostMapping("/exchange/items")
    public Result<String> create(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody PointExchangeItemSaveDTO dto
    ) {
        requireAdmin(userId, role);
        pointService.createExchangeItem(dto);
        return Result.successMessage("兑换项创建成功");
    }

    @PutMapping("/exchange/items/{id}")
    public Result<String> update(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @Valid @RequestBody PointExchangeItemSaveDTO dto
    ) {
        requireAdmin(userId, role);
        pointService.updateExchangeItem(id, dto);
        return Result.successMessage("兑换项更新成功");
    }

    @PutMapping("/exchange/items/{id}/status")
    public Result<String> updateStatus(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @RequestParam("status") String status
    ) {
        requireAdmin(userId, role);
        pointService.updateExchangeItemStatus(id, status);
        return Result.successMessage("兑换项状态更新成功");
    }

    @DeleteMapping("/exchange/items/{id}")
    public Result<String> delete(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id
    ) {
        requireAdmin(userId, role);
        pointService.deleteExchangeItem(id);
        return Result.successMessage("兑换项删除成功");
    }
}
