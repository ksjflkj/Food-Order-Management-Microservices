package com.foodorder.authuser.controller;

import com.foodorder.authuser.dto.PasswordChangeDTO;
import com.foodorder.authuser.dto.PhoneUpdateDTO;
import com.foodorder.authuser.dto.SendCodeDTO;
import com.foodorder.authuser.dto.UserUpdateDTO;
import com.foodorder.authuser.service.UserService;
import com.foodorder.authuser.service.impl.AuthRateLimitServiceImpl;
import com.foodorder.authuser.vo.UserInfoVO;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/user")
public class UserController {
    private final UserService userService;
    private final AuthRateLimitServiceImpl rateLimitService;

    public UserController(UserService userService, AuthRateLimitServiceImpl rateLimitService) {
        this.userService = userService;
        this.rateLimitService = rateLimitService;
    }

    @GetMapping("/me")
    public Result<UserInfoVO> me(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(userService.getCurrentUserInfo(requireUserId(userId)));
    }

    @PutMapping("/update")
    public Result<String> update(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody UserUpdateDTO dto
    ) {
        userService.updateUserInfo(requireUserId(userId), dto);
        return Result.successMessage("更新成功");
    }

    @PostMapping("/change-password")
    public Result<String> changePassword(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody PasswordChangeDTO dto,
            jakarta.servlet.http.HttpServletRequest request
    ) {
        userService.changePassword(requireUserId(userId), dto, clientIp(request), request.getHeader("User-Agent"));
        return Result.successMessage("密码修改成功");
    }

    /** Backward-compatible overload for direct callers that do not have a request context. */
    public Result<String> changePassword(Long userId, PasswordChangeDTO dto) {
        userService.changePassword(requireUserId(userId), dto);
        return Result.successMessage("密码修改成功");
    }

    @PostMapping("/send-code")
    public Result<String> sendPhoneCode(
            @Valid @RequestBody SendCodeDTO dto,
            jakarta.servlet.http.HttpServletRequest request
    ) {
        // 与 AuthController.sendRegisterCode 对齐补上频控（审查报告 L-3）：
        // 此前登录用户可对任意手机号无限触发验证码，接入真实短信通道后即成轰炸放大器。
        rateLimitService.checkSendCode(dto.getPhone(), clientIp(request), "bind");
        userService.sendPhoneCode(dto.getPhone());
        return Result.successMessage("验证码已发送");
    }

    @PostMapping("/update-phone")
    public Result<String> updatePhone(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody PhoneUpdateDTO dto
    ) {
        userService.updatePhone(requireUserId(userId), dto);
        return Result.successMessage("手机号更新成功");
    }

    // 与 AuthController.clientIp 同一信任模型：只认网关注入的 X-Client-IP，缺失时退回 remoteAddr。
    private String clientIp(jakarta.servlet.http.HttpServletRequest request) {
        String trustedClientIp = request.getHeader(SecurityConstants.CLIENT_IP_HEADER);
        if (trustedClientIp != null && !trustedClientIp.isBlank()) {
            return trustedClientIp.trim();
        }
        return request.getRemoteAddr();
    }

}
