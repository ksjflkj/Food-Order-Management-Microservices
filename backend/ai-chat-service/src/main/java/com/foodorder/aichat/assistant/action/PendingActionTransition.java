package com.foodorder.aichat.assistant.action;

public enum PendingActionTransition {
    CLAIMED,
    UPDATED,
    SUCCEEDED,
    CANCELLED,
    NOT_FOUND,
    FORBIDDEN,
    CONFLICT,
    INVALID_TOKEN
}
