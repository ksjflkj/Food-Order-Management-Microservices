package com.foodorder.aichat.assistant.action;

public enum AssistantActionStatus {
    PENDING_CONFIRMATION,
    EXECUTING,
    SUCCEEDED,
    FAILED,
    RETRYABLE,
    CANCELLED,
    EXPIRED
}
