package com.foodorder.aichat.assistant.action;

import java.util.Map;

public interface AssistantActionHandler {
    AssistantActionType type();

    Map<String, Object> execute(PendingAction action);
}
