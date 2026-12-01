package com.foodorder.aichat.controller;

import com.foodorder.aichat.assistant.action.AssistantActionService;
import com.foodorder.aichat.dto.ActionConfirmDTO;
import com.foodorder.aichat.vo.AssistantActionVO;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chat/assistant/actions")
public class AssistantActionController {
    private static final String LOGIN_REQUIRED_MESSAGE = "请先登录后再使用智能助手";

    private final AssistantActionService assistantActionService;

    public AssistantActionController(AssistantActionService assistantActionService) {
        this.assistantActionService = assistantActionService;
    }

    @GetMapping("/{actionId}")
    public Result<AssistantActionVO> getAction(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable String actionId
    ) {
        if (isMissingLogin(userId, username, role)) {
            return Result.fail(LOGIN_REQUIRED_MESSAGE);
        }
        return Result.success(assistantActionService.getAction(userId, role, actionId));
    }

    @PostMapping("/{actionId}/cancel")
    public Result<AssistantActionVO> cancelAction(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @PathVariable String actionId
    ) {
        if (isMissingLogin(userId, username, role)) {
            return Result.fail(LOGIN_REQUIRED_MESSAGE);
        }
        return Result.success(assistantActionService.cancelAction(userId, role, actionId));
    }

    @PostMapping("/{actionId}/confirm")
    public Result<AssistantActionVO> confirmAction(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @PathVariable String actionId,
            @Valid @RequestBody ActionConfirmDTO request
    ) {
        if (isMissingLogin(userId, username, role)) {
            return Result.fail(LOGIN_REQUIRED_MESSAGE);
        }
        String requestKey = idempotencyKey == null || idempotencyKey.isBlank()
                ? request.getClientRequestId()
                : idempotencyKey;
        return Result.success(assistantActionService.confirmAction(
                userId, role, actionId, request.getConfirmationToken(), requestKey
        ));
    }

    private boolean isMissingLogin(Long userId, String username, String role) {
        return userId == null || username == null || username.isBlank()
                || role == null || role.isBlank() || "GUEST".equals(role);
    }
}
