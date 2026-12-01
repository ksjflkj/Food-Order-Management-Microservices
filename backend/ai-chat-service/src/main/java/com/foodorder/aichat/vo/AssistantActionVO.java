package com.foodorder.aichat.vo;

import com.foodorder.aichat.assistant.action.AssistantActionStatus;
import com.foodorder.aichat.assistant.action.AssistantActionType;

import java.time.Instant;
import java.util.Map;
import lombok.Getter;

@Getter
public class AssistantActionVO {
    private final String actionId;
    private final AssistantActionType type;
    private final AssistantActionStatus status;
    private final Map<String, Object> summary;
    private final Instant createdAt;
    private final Instant expiresAt;

    public AssistantActionVO(
            String actionId,
            AssistantActionType type,
            AssistantActionStatus status,
            Map<String, Object> summary,
            Instant createdAt,
            Instant expiresAt
    ) {
        this.actionId = actionId;
        this.type = type;
        this.status = status;
        this.summary = summary;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

}
