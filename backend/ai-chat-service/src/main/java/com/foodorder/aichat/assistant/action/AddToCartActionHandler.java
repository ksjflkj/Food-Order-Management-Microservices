package com.foodorder.aichat.assistant.action;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class AddToCartActionHandler implements AssistantActionHandler {
    private final CartActionHandlerSupport support;

    public AddToCartActionHandler(CartActionHandlerSupport support) {
        this.support = support;
    }

    @Override
    public AssistantActionType type() {
        return AssistantActionType.ADD_TO_CART;
    }

    @Override
    public Map<String, Object> execute(PendingAction action) {
        return support.execute(action);
    }
}
