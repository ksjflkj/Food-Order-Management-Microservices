package com.foodorder.aichat.controller;

import com.foodorder.aichat.dto.ChatMessageDTO;
import com.foodorder.aichat.service.ChatService;
import com.foodorder.aichat.service.PythonAiEngineService;
import com.foodorder.common.exception.BusinessException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import com.foodorder.aichat.vo.ChatMessageVO;
import com.foodorder.aichat.vo.ChatResponseVO;
import com.foodorder.aichat.resilience.AiStreamGuard;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Objects;

@RestController
@RequestMapping("/api/chat")
public class ChatController {
    private static final String LOGIN_REQUIRED_MESSAGE = "请先登录后再使用智能客服～";

    private final ChatService chatService;
    private final AiStreamGuard streamGuard;
    private final PythonAiEngineService pythonEngine;

    /**
     * {@code streamGuard} 是必填依赖，不再提供「省略护栏」的窄构造器。
     * 它控制单用户并发租约、idle timeout 与 max duration；一旦为 null，流式接口就退化成
     * 无并发上限、无超时的裸调用。为了单测少写一个 mock 而把这种状态做成合法对象状态，
     * 代价是永久在生产代码里留一条降级分支。
     */
    public ChatController(ChatService chatService, AiStreamGuard streamGuard) {
        this(chatService, streamGuard, null);
    }

    @Autowired
    public ChatController(ChatService chatService, AiStreamGuard streamGuard,
            ObjectProvider<PythonAiEngineService> python) {
        this.chatService = Objects.requireNonNull(chatService, "chatService");
        this.streamGuard = Objects.requireNonNull(streamGuard, "streamGuard");
        this.pythonEngine = python == null ? null : python.getIfAvailable();
    }

    @PostMapping("/send")
    public Result<ChatResponseVO> sendMessage(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody ChatMessageDTO dto
    ) {
        if (isMissingLogin(userId, username, role)) {
            return Result.fail(LOGIN_REQUIRED_MESSAGE);
        }
        return Result.success(chatService.sendMessage(userId, username, role, dto));
    }

    public Flux<ServerSentEvent<String>> sendMessageStream(
            Long userId, String username, String role, ChatMessageDTO dto
    ) {
        return sendMessageStream(userId, username, role, null, dto);
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> sendMessageStream(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @RequestHeader(value = SecurityConstants.CLIENT_IP_HEADER, required = false) String clientIp,
            @Valid @RequestBody ChatMessageDTO dto
    ) {
        return streamWithAdmission(userId, username, role, clientIp, dto);
    }

    Flux<ServerSentEvent<String>> streamWithAdmission(
            Long userId, String username, String role, String clientIp, ChatMessageDTO dto
    ) {
        if (isMissingLogin(userId, username, role)) {
            return Flux.just(ServerSentEvent.<String>builder().data(LOGIN_REQUIRED_MESSAGE).build());
        }
        return streamGuard.protect(
                        userId, clientIp,
                        () -> chatService.sendMessageStream(userId, username, role, dto)
                )
                .map(chunk -> ServerSentEvent.<String>builder().data(chunk).build());
    }

    public Result<List<ChatMessageVO>> getHistory(Long userId, String username, String role) {
        return getHistory(userId, username, role, null);
    }

    @GetMapping("/history")
    public Result<List<ChatMessageVO>> getHistory(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @RequestParam(value = "conversationId", required = false) String conversationId
    ) {
        if (isMissingLogin(userId, username, role)) {
            return Result.success(List.of());
        }
        if (conversationId == null) { return Result.success(chatService.getHistory(userId, username, role)); }
        return Result.success(requirePython().history(userId, normalizeRole(role), conversationId));
    }

    public Result<String> clearSession(Long userId, String username, String role) {
        return clearSession(userId, username, role, null);
    }

    @DeleteMapping("/session")
    public Result<String> clearSession(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @RequestParam(value = "conversationId", required = false) String conversationId
    ) {
        if (!isMissingLogin(userId, username, role)) {
            if (conversationId == null) { chatService.clearSession(userId, username, role); }
            else { requirePython().clear(userId, normalizeRole(role), conversationId); }
        }
        return Result.successMessage("会话已清空");
    }

    private boolean isMissingLogin(Long userId, String username, String role) {
        return userId == null || username == null || username.isBlank()
                || role == null || role.isBlank() || "GUEST".equals(role);
    }

    private String normalizeRole(String role) { return role.trim().toUpperCase(java.util.Locale.ROOT); }

    private PythonAiEngineService requirePython() {
        if (pythonEngine == null) { throw new BusinessException(403, "实验会话当前未开放"); }
        return pythonEngine;
    }
}
