package com.foodorder.aichat.assistant.action;

import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class AssistantActionExecutor {
    private final Map<AssistantActionType, AssistantActionHandler> handlers;

    public AssistantActionExecutor(List<AssistantActionHandler> registeredHandlers) {
        Map<AssistantActionType, AssistantActionHandler> byType =
                new EnumMap<>(AssistantActionType.class);
        for (AssistantActionHandler handler : registeredHandlers) {
            if (byType.putIfAbsent(handler.type(), handler) != null) {
                throw new IllegalStateException("Duplicate assistant action handler: " + handler.type());
            }
        }
        this.handlers = Map.copyOf(byType);
    }

    public Map<String, Object> execute(PendingAction action) {
        AssistantActionHandler handler = handlers.get(action.type());
        if (handler == null) {
            throw new BusinessException(409, "该助手动作暂未开放");
        }
        return handler.execute(action);
    }
}
