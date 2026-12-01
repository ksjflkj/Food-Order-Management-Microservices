package com.foodorder.aichat.vo;

import com.foodorder.aichat.assistant.action.AssistantActionStatus;
import com.foodorder.aichat.assistant.action.AssistantActionType;

import java.time.Instant;
import java.util.Map;
import lombok.Getter;

@Getter
public class ActionProposalVO {
    private final String actionId;
    private final AssistantActionType type;
    private final AssistantActionStatus status;
    private final Map<String, Object> summary;
    private final Instant expiresAt;
    private final String confirmationToken;

    public ActionProposalVO(
            String actionId,
            AssistantActionType type,
            AssistantActionStatus status,
            Map<String, Object> summary,
            Instant expiresAt,
            String confirmationToken
    ) {
        this.actionId = actionId;
        this.type = type;
        this.status = status;
        this.summary = summary;
        this.expiresAt = expiresAt;
        this.confirmationToken = confirmationToken;
    }

}
