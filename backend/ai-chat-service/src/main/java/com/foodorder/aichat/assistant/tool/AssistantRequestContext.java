package com.foodorder.aichat.assistant.tool;

public record AssistantRequestContext(
        String requestId,
        Long userId,
        String username,
        String role,
        Long orderId,
        Long merchantId,
        String proposalActionId
) {
    public AssistantRequestContext(String requestId, Long userId, String username, String role, Long orderId, Long merchantId) {
        this(requestId, userId, username, role, orderId, merchantId, null);
    }
}
