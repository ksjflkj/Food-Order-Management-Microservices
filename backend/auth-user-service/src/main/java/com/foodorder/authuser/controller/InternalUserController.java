package com.foodorder.authuser.controller;

import com.foodorder.authuser.service.UserService;
import com.foodorder.authuser.vo.UserSummaryVO;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/user")
public class InternalUserController {
    private final UserService userService;

    public InternalUserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/{id}/summary")
    public Result<UserSummaryVO> summary(@PathVariable Long id) {
        return Result.success(userService.getUserSummary(id));
    }

    @GetMapping("/summaries")
    public Result<List<UserSummaryVO>> summaries(@RequestParam("ids") List<Long> ids) {
        return Result.success(userService.listUserSummaries(normalizeSummaryIds(ids)));
    }

    @GetMapping("/count")
    public Result<Long> count() {
        return Result.success(userService.countUsers());
    }

    @PostMapping("/{id}/promote-merchant")
    public Result<String> promoteMerchant(@PathVariable Long id) {
        userService.promoteToMerchant(id);
        return Result.successMessage("用户已提升为商家角色");
    }

    private List<Long> normalizeSummaryIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        if (ids.size() > UserService.MAX_SUMMARY_BATCH_SIZE) {
            throw new BusinessException("用户ID数量不能超过" + UserService.MAX_SUMMARY_BATCH_SIZE + "个");
        }
        for (Long id : ids) {
            if (id == null || id <= 0) {
                throw new BusinessException("用户ID必须为正数");
            }
        }
        return ids.stream().distinct().toList();
    }
}
