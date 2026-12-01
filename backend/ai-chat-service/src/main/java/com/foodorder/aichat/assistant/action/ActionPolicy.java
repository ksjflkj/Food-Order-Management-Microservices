package com.foodorder.aichat.assistant.action;

import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Set;

@Component
public class ActionPolicy {
    private static final Set<AssistantActionType> USER_ACTIONS = EnumSet.of(
            AssistantActionType.ADD_TO_CART,
            AssistantActionType.UPDATE_CART,
            AssistantActionType.REMOVE_CART,
            AssistantActionType.CREATE_ORDER,
            AssistantActionType.SUBMIT_REFUND_REQUEST,
            AssistantActionType.SUBMIT_AFTER_SALE_REQUEST
    );
    private static final Set<AssistantActionType> CONFIRMATION_REQUIRED =
            EnumSet.allOf(AssistantActionType.class);

    public boolean isAllowed(String role, AssistantActionType type) {
        return "USER".equals(role) && type != null && USER_ACTIONS.contains(type);
    }

    public boolean requiresConfirmation(AssistantActionType type) {
        return type != null && CONFIRMATION_REQUIRED.contains(type);
    }

    public void requireAllowed(String role, AssistantActionType type) {
        if (!isAllowed(role, type)) {
            throw new BusinessException(403, "当前角色无权执行该助手动作");
        }
    }
}
