package com.foodorder.aichat.assistant.action;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record PendingAction(
        String actionId,
        Long userId,
        String role,
        AssistantActionType type,
        AssistantActionStatus status,
        String confirmationTokenHash,
        Map<String, Object> summary,
        Instant createdAt,
        Instant expiresAt
) {
    public PendingAction {
        summary = summary == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(summary));
    }

    public PendingAction withStatus(AssistantActionStatus newStatus) {
        return new PendingAction(
                actionId, userId, role, type, newStatus, confirmationTokenHash,
                summary, createdAt, expiresAt
        );
    }

    public PendingAction withStatusAndSummary(
            AssistantActionStatus newStatus,
            Map<String, Object> newSummary
    ) {
        return new PendingAction(
                actionId, userId, role, type, newStatus, confirmationTokenHash,
                newSummary, createdAt, expiresAt
        );
    }
}
