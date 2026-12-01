package com.foodorder.aichat.assistant.audit;

import com.foodorder.aichat.assistant.action.AssistantActionStatus;
import com.foodorder.aichat.assistant.action.AssistantActionType;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record AssistantActionAuditRecord(
        String actionId,
        Long userId,
        String role,
        AssistantActionType type,
        String resourceType,
        String resourceId,
        AssistantActionStatus status,
        String requestHash,
        Map<String, Object> summary,
        Instant confirmationTime,
        Instant executionTime,
        String resultCode,
        String errorCode,
        Instant createdAt,
        Instant updatedAt,
        Instant expiresAt
) {
    public AssistantActionAuditRecord {
        summary = summary == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(summary));
    }

    public AssistantActionAuditRecord withStatus(
            AssistantActionStatus newStatus,
            String newResultCode,
            String newErrorCode,
            Instant newUpdatedAt
    ) {
        return new AssistantActionAuditRecord(
                actionId, userId, role, type, resourceType, resourceId,
                newStatus, requestHash, summary, confirmationTime, executionTime,
                newResultCode, newErrorCode, createdAt, newUpdatedAt, expiresAt
        );
    }
}
