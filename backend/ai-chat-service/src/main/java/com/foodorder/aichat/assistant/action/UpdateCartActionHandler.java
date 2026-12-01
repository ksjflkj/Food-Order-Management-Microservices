package com.foodorder.aichat.assistant.action;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class UpdateCartActionHandler implements AssistantActionHandler {
    private final CartActionHandlerSupport support;

    public UpdateCartActionHandler(CartActionHandlerSupport support) {
        this.support = support;
    }

    @Override
    public AssistantActionType type() {
        return AssistantActionType.UPDATE_CART;
    }

    @Override
    public Map<String, Object> execute(PendingAction action) {
        return support.execute(action);
    }
}
