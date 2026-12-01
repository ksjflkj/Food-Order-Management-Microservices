package com.foodorder.aichat.assistant.action;

import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AssistantCartMutationCommand;
import com.foodorder.aichat.client.dto.AssistantCartMutationDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class CartActionHandlerSupport {
    private final OrderActionClient client;

    public CartActionHandlerSupport(OrderActionClient client) {
        this.client = client;
    }

    public Map<String, Object> execute(PendingAction action) {
        Map<String, Object> summary = action.summary();
        AssistantCartMutationDTO changed = AssistantRemoteCall.requireData(
                () -> client.mutateCart(
                        action.userId(),
                        new AssistantCartMutationCommand(
                                action.actionId(),
                                operation(action.type()),
                                optionalLong(summary, "cartItemId"),
                                optionalLong(summary, "dishId"),
                                optionalLong(summary, "skuId"),
                                optionalString(summary, "selectedSpecs"),
                                requiredInteger(summary, "expectedQuantity"),
                                requiredInteger(summary, "targetQuantity")
                        )
                ),
                "购物车更新服务暂时不可用"
        );
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("cartItemId", changed.cartItemId());
        result.put("currentQuantity", changed.quantity());
        result.put("cartStatus", changed.status());
        result.put("cartPath", "/app/cart");
        return result;
    }

    private String operation(AssistantActionType type) {
        return switch (type) {
            case ADD_TO_CART -> "ADD";
            case UPDATE_CART -> "UPDATE";
            case REMOVE_CART -> "REMOVE";
            default -> throw new BusinessException(409, "购物车动作类型无效");
        };
    }

    private Long optionalLong(Map<String, Object> summary, String field) {
        Object value = summary.get(field);
        return value == null ? null : Long.valueOf(value.toString());
    }

    private Integer requiredInteger(Map<String, Object> summary, String field) {
        Object value = summary.get(field);
        if (value == null) {
            throw new BusinessException(409, "购物车预览缺少必要字段，请重新预览");
        }
        return Integer.valueOf(value.toString());
    }

    private String optionalString(Map<String, Object> summary, String field) {
        Object value = summary.get(field);
        return value == null ? null : value.toString();
    }
}
