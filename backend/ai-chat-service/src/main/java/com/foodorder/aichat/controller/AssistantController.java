package com.foodorder.aichat.controller;

import com.foodorder.aichat.assistant.orchestration.AssistantOrchestrator;
import com.foodorder.aichat.dto.AssistantTurnDTO;
import com.foodorder.aichat.vo.AssistantTurnVO;
import com.foodorder.aichat.vo.AssistantTurnStreamEventVO;
import com.foodorder.aichat.vo.AssistantCapabilitiesVO;
import com.foodorder.aichat.resilience.AiStreamGuard;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.util.Objects;

@RestController
@RequestMapping("/api/chat/assistant")
public class AssistantController {
    private static final String LOGIN_REQUIRED_MESSAGE = "请先登录后再使用智能助手";

    private final AssistantOrchestrator assistantOrchestrator;
    private final AiStreamGuard streamGuard;

    /**
     * {@code streamGuard} 是必填依赖，不再提供「省略护栏」的窄构造器。
     * 它控制单用户并发租约、idle timeout 与 max duration；一旦为 null，流式接口就退化成
     * 无并发上限、无超时的裸调用。为了单测少写一个 mock 而把这种状态做成合法对象状态，
     * 代价是永久在生产代码里留一条降级分支。
     */
    public AssistantController(AssistantOrchestrator assistantOrchestrator, AiStreamGuard streamGuard) {
        this.assistantOrchestrator = Objects.requireNonNull(assistantOrchestrator, "assistantOrchestrator");
        this.streamGuard = Objects.requireNonNull(streamGuard, "streamGuard");
    }

    @GetMapping("/capabilities")
    public Result<AssistantCapabilitiesVO> capabilities(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role
    ) {
        if (isMissingLogin(userId, username, role)) { return Result.success(new AssistantCapabilitiesVO(false)); }
        return Result.success(new AssistantCapabilitiesVO(assistantOrchestrator.pythonSyncAvailable(userId, role),
                assistantOrchestrator.pythonProposalStage(userId,role), assistantOrchestrator.pythonStreamAvailable(userId,role)));
    }

    @PostMapping("/turn")
    public Result<AssistantTurnVO> turn(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @Valid @RequestBody AssistantTurnDTO request
    ) {
        if (isMissingLogin(userId, username, role)) {
            return Result.fail(LOGIN_REQUIRED_MESSAGE);
        }
        return Result.success(assistantOrchestrator.turn(userId, username, role, request));
    }

    public Flux<ServerSentEvent<AssistantTurnStreamEventVO>> turnStream(
            Long userId, String username, String role, AssistantTurnDTO request
    ) {
        return turnStream(userId, username, role, null, request);
    }

    @PostMapping(value = "/turn/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<AssistantTurnStreamEventVO>> turnStream(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USERNAME_HEADER, required = false) String username,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false) String role,
            @RequestHeader(value = SecurityConstants.CLIENT_IP_HEADER, required = false) String clientIp,
            @Valid @RequestBody AssistantTurnDTO request
    ) {
        return streamWithAdmission(userId, username, role, clientIp, request);
    }

    Flux<ServerSentEvent<AssistantTurnStreamEventVO>> streamWithAdmission(
            Long userId, String username, String role, String clientIp, AssistantTurnDTO request
    ) {
        if (isMissingLogin(userId, username, role)) {
            return Flux.just(sse(AssistantTurnStreamEventVO.error(LOGIN_REQUIRED_MESSAGE)));
        }
        return streamGuard.protect(
                        userId, clientIp,
                        () -> assistantOrchestrator.turnStream(userId, username, role, request)
                )
                .map(this::sse);
    }

    private ServerSentEvent<AssistantTurnStreamEventVO> sse(AssistantTurnStreamEventVO event) {
        return ServerSentEvent.<AssistantTurnStreamEventVO>builder()
                .event(event.getType())
                .data(event)
                .build();
    }

    private boolean isMissingLogin(Long userId, String username, String role) {
        return userId == null || username == null || username.isBlank()
                || role == null || role.isBlank() || "GUEST".equals(role);
    }
}
