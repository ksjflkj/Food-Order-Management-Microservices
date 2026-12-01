package com.foodorder.aichat.assistant.action;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class RemoveCartActionHandler implements AssistantActionHandler {
    private final CartActionHandlerSupport support;

    public RemoveCartActionHandler(CartActionHandlerSupport support) {
        this.support = support;
    }

    @Override
    public AssistantActionType type() {
        return AssistantActionType.REMOVE_CART;
    }

    @Override
    public Map<String, Object> execute(PendingAction action) {
        return support.execute(action);
    }
}
