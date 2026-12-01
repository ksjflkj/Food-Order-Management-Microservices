package com.foodorder.authuser.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.authuser.dto.AdminUserQueryDTO;
import com.foodorder.authuser.entity.User;
import com.foodorder.authuser.service.AdminUserService;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {
    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping("/page")
    public Result<Page<User>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            AdminUserQueryDTO queryDTO
    ) {
        requireAdmin(userId, role);
        return Result.success(adminUserService.pageUsers(queryDTO));
    }

    @PostMapping("/{id}/status")
    public Result<String> updateStatus(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable Long id,
            @RequestParam Integer status
    ) {
        requireAdmin(userId, role);
        adminUserService.updateUserStatus(id, status);
        return Result.successMessage(status == 0 ? "用户已禁用" : "用户已恢复正常");
    }
}
