package com.foodorder.aichat.assistant.audit;

import com.foodorder.aichat.assistant.action.AssistantActionStatus;
import com.foodorder.aichat.assistant.action.PendingAction;

import java.time.Instant;
import java.util.Optional;

public interface AssistantActionAuditRepository {
    void create(PendingAction action);

    Optional<AssistantActionAuditRecord> find(String actionId);

    boolean transition(
            String actionId,
            Long userId,
            String role,
            AssistantActionStatus expectedStatus,
            AssistantActionStatus targetStatus,
            String resultCode,
            String errorCode,
            Instant updatedAt
    );

    boolean transitionWithSummary(
            String actionId,
            Long userId,
            String role,
            AssistantActionStatus expectedStatus,
            AssistantActionStatus targetStatus,
            String resultCode,
            String errorCode,
            java.util.Map<String, Object> summary,
            Instant updatedAt
    );
}
