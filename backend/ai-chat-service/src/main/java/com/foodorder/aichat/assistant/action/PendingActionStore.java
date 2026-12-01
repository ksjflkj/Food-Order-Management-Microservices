package com.foodorder.aichat.assistant.action;

import java.util.Optional;

public interface PendingActionStore {
    void save(PendingAction action, long ttlSeconds);

    Optional<PendingAction> find(String actionId);

    PendingActionTransition claim(
            String actionId,
            Long userId,
            String role,
            String confirmationTokenHash
    );

    PendingActionTransition complete(
            String actionId,
            Long userId,
            String role,
            AssistantActionStatus targetStatus,
            java.util.Map<String, Object> summary
    );

    PendingActionTransition cancel(String actionId, Long userId, String role);
}
